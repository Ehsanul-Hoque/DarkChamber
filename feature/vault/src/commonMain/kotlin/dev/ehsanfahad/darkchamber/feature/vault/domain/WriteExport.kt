package dev.ehsanfahad.darkchamber.feature.vault.domain

import dev.ehsanfahad.darkchamber.core.model.NotSavedKind
import dev.ehsanfahad.darkchamber.core.model.NotSavedReason
import dev.ehsanfahad.darkchamber.core.model.NotSavedReporter
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.model.flatMap
import dev.ehsanfahad.darkchamber.core.scrub.Scrubber
import dev.ehsanfahad.darkchamber.core.scrub.ScrubbingSink
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Where the writing is: [file] of [files] (counted from one) is being written, and [written] of [total] bytes
 * have been read — the items' stored sizes.
 */
internal data class ExportProgress(
    val file: Int,
    val files: Int,
    val written: Long,
    val total: Long,
)

/** How the writing ended, in counts only. */
internal data class ExportResult(
    val exported: Int,
    val couldNotVerify: Int,
    val outOfSpace: Int,
    val couldNotExport: Int,
    /** Files a stop or a lock ended: the one being written, and those never started. */
    val notFinished: Int,
)

/**
 * Writes an export's files into the destination the user chose: each item read whole through the vault,
 * which checks every chunk and the whole file as it goes, cleaned on the way by its plan or left as stored.
 * Nothing is staged: the plaintext goes from the vault's read to the destination's file, in bounded memory.
 * Runs on [ioContext]: every read decrypts.
 */
internal class WriteExport(
    private val items: VaultItems,
    private val notSaved: NotSavedReporter,
    private val ioContext: CoroutineContext,
) {
    /**
     * Writes [entries] into [destination], in order, reporting as it reads which file it is on and how many bytes
     * of the items' stored sizes it has read ([ExportProgress]) — so the bar may end a little early (cleaning only
     * removes) and never late.
     *
     * **A file that does not end complete is deleted**, and the export goes on to the next: a failed check
     * (partway, or of the whole file after its last byte), a failed write, a full disk. A stop — [userStopped],
     * the vault locking, or the calling job ending with the screen — deletes the file being written and starts
     * no other. A file the destination refuses to delete is still counted as not exported, never as gone.
     *
     * Every way out closes [destination]. A lock, or the job ending, also tells [notSaved] what did not finish and
     * which failures were met, since the screen that would have said so goes with it.
     */
    suspend operator fun invoke(
        entries: List<ExportEntry>,
        destination: ExportDestination,
        userStopped: () -> Boolean,
        onProgress: (ExportProgress) -> Unit = {},
    ): ExportResult {
        val total = entries.sumOf { it.size }
        val ends = mutableListOf<Written>()
        var done = 0L
        var screenGone = false
        try {
            withContext(ioContext) {
                val job = coroutineContext[Job]
                val stillWanted = { !userStopped() && job?.isActive != false }
                for ((index, entry) in entries.withIndex()) {
                    val before = done
                    val end =
                        if (stillWanted()) {
                            writeOne(entry, destination, stillWanted) { read ->
                                onProgress(ExportProgress(index + 1, entries.size, before + read, total))
                            }
                        } else {
                            Written.Stopped
                        }
                    if (end == Written.Stopped) break
                    ends += end
                    done = before + entry.size
                }
            }
        } catch (e: CancellationException) {
            screenGone = true
            throw e
        } finally {
            destination.close()
            // Unfinished files the user did not stop were stopped by a lock, or the screen went: report.
            if (!userStopped() && (ends.size < entries.size || screenGone)) report(ends.toResult(entries.size))
        }
        return ends.toResult(entries.size)
    }

    /** The counts of these ends, out of [planned] files: any file without an end was not finished. */
    private fun List<Written>.toResult(planned: Int) =
        ExportResult(
            exported = count { it == Written.Exported },
            couldNotVerify = count { it == Written.Unverified },
            outOfSpace = count { it == Written.OutOfSpace },
            couldNotExport = count { it == Written.Failed },
            notFinished = planned - size,
        )

    /**
     * Tells the record what a lock left undone, for the next unlocked screen — the lock takes this screen and its
     * result with it, so the failures already met go too. A stop the user pressed is not a loss to report later:
     * the screen that tells it is theirs.
     */
    private fun report(result: ExportResult) {
        val lines =
            listOf(
                NotSavedReason.Locked to result.notFinished,
                NotSavedReason.CouldNotVerify to result.couldNotVerify,
                NotSavedReason.OutOfSpace to result.outOfSpace,
                NotSavedReason.CouldNotSave to result.couldNotExport,
            )
        for ((reason, count) in lines) {
            if (count > 0) notSaved.report(NotSavedKind.Export, reason, count)
        }
    }

    /**
     * Writes one file: created, read whole through the vault into it (through its plan when it has one), closed.
     * A file that does not end complete is deleted — whatever was written of it may be part of a file that failed
     * its check, or cut short — and the answer says why it did not.
     */
    private fun writeOne(
        entry: ExportEntry,
        destination: ExportDestination,
        stillWanted: () -> Boolean,
        onRead: (Long) -> Unit,
    ): Written {
        val file =
            when (val created = destination.create(entry.item)) {
                is Outcome.Err -> return whyNot(created.error, failure = null, destination)
                is Outcome.Ok -> created.value
            }
        val target = KeepsFailure(file.sink)
        val written =
            into(entry, target).flatMap { into ->
                items
                    .open(entry.id, CountingSink(into, onRead), stillWanted)
                    .flatMap { (into as? ScrubbingSink)?.finish() ?: Outcome.Ok(Unit) }
            }
        return when (val closed = written.flatMap { target.closed() }) {
            is Outcome.Ok -> {
                Written.Exported
            }

            is Outcome.Err -> {
                file.delete()
                whyNot(closed.error, target.failure, destination)
            }
        }
    }

    /**
     * Why a file ended without being exported: the create's or the read's [error], or the destination's own
     * [failure] while writing. Only the destination names a full disk — its create's answer, or what it threw.
     */
    private fun whyNot(
        error: VaultError,
        failure: IOException?,
        destination: ExportDestination,
    ): Written {
        val full = error == VaultError.Storage.Full || failure?.let(destination::failureOf) == VaultError.Storage.Full
        return when {
            error == VaultError.Stopped -> Written.Stopped
            error.failsVerification() -> Written.Unverified
            full -> Written.OutOfSpace
            else -> Written.Failed
        }
    }

    /** Where the vault writes [entry]'s plaintext: through its plan into [file], or straight into [file]. */
    private fun into(
        entry: ExportEntry,
        file: RawSink,
    ): Outcome<RawSink> = entry.plan?.let { Scrubber.applying(it, entry.size, file) } ?: Outcome.Ok(file)
}

/** How one file of an export ended. */
private enum class Written { Exported, Unverified, OutOfSpace, Failed, Stopped }

/**
 * The destination's own sink, keeping the first failure it threw — the one failure only the destination can
 * name (a full disk), which reaches the writer wrapped as the vault's `Io` and must not be confused with a
 * failure of the vault's own read.
 *
 * A provider may throw something other than an `IOException` (a document provider's own runtime exception): it is
 * kept and passed on as one, so every path that answers a failed write — the partial file deleted, the file counted
 * as not exported — answers it too, and nothing escapes the export to be taken for a lock.
 */
private class KeepsFailure(
    private val sink: RawSink,
) : RawSink {
    var failure: IOException? = null
        private set

    override fun write(
        source: Buffer,
        byteCount: Long,
    ) = kept { sink.write(source, byteCount) }

    override fun flush() = kept { sink.flush() }

    override fun close() = kept { sink.close() }

    /** Closes the sink: [Outcome.Ok], or the failure the close threw (a last write that did not fit). */
    fun closed(): Outcome<Unit> =
        try {
            close()
            Outcome.Ok(Unit)
        } catch (e: IOException) {
            Outcome.Err(VaultError.Io(e))
        }

    @Suppress("TooGenericExceptionCaught") // A provider's own exception, whatever it is: see the class KDoc.
    private fun kept(action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            val failed = e as? IOException ?: IOException("the destination failed", e)
            if (failure == null) failure = failed
            throw failed
        }
    }
}

/** Passes every byte on to [sink], telling [onBytes] how many have passed so far. */
private class CountingSink(
    private val sink: RawSink,
    private val onBytes: (Long) -> Unit,
) : RawSink {
    private var count = 0L

    override fun write(
        source: Buffer,
        byteCount: Long,
    ) {
        sink.write(source, byteCount)
        count += byteCount
        onBytes(count)
    }

    override fun flush() = sink.flush()

    override fun close() = sink.close()
}
