package dev.ehsanfahad.darkchamber.feature.vault

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.vault.RangeReader
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff
import dev.ehsanfahad.darkchamber.feature.vault.api.PendingShare
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareHandoff
import kotlinx.coroutines.CompletableDeferred
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.readByteArray
import kotlin.time.Duration

/**
 * An item's plaintext served by position, as the vault's range reader serves it. [onRead] runs before
 * each read and may answer instead (a lock, a failed check); [closes] counts closes.
 */
internal class BytesRangeReader(
    private val bytes: ByteArray,
    private val onRead: (position: Long) -> Outcome<Int>? = { null },
) : RangeReader {
    var closes = 0
        private set
    var reads = 0
        private set

    override val length: Long get() = bytes.size.toLong()

    override fun readAt(
        position: Long,
        into: ByteArray,
        offset: Int,
        size: Int,
    ): Outcome<Int> {
        reads++
        return onRead(position) ?: copy(position, into, offset, size)
    }

    private fun copy(
        position: Long,
        into: ByteArray,
        offset: Int,
        size: Int,
    ): Outcome<Int> {
        if (position >= bytes.size) return Outcome.Ok(RangeReader.END)
        val count = minOf(size.toLong(), bytes.size - position).toInt()
        bytes.copyInto(into, offset, position.toInt(), position.toInt() + count)
        return Outcome.Ok(count)
    }

    override fun close() {
        closes++
    }
}

/**
 * A tiny PNG of [chunks] (type, data) between its header and its end, with zero checksums — the
 * scrubber's walk reads structure, not checksums. The scrubber's own suite tests real files; these
 * only need to be told apart: a text chunk keyed `Author` is an owner, `tIME` a date taken.
 */
internal fun png(vararg chunks: Pair<String, ByteArray>): ByteArray {
    val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    val header =
        ByteArray(13).also {
            it[3] = 1
            it[7] = 1
            it[8] = 8
            it[9] = 2
        }
    val all = listOf("IHDR" to header) + chunks + listOf("IDAT" to ByteArray(4), "IEND" to ByteArray(0))
    return all.fold(signature) { file, (type, data) -> file + chunk(type, data) }
}

private fun chunk(
    type: String,
    data: ByteArray,
): ByteArray {
    val size = data.size
    val length = byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte())
    return length + type.encodeToByteArray() + data + ByteArray(4)
}

/** A text chunk with [keyword] and [value]. */
internal fun text(
    keyword: String,
    value: String,
): Pair<String, ByteArray> = "tEXt" to (keyword.encodeToByteArray() + 0 + value.encodeToByteArray())

/** A last-modified time chunk. */
internal val time: Pair<String, ByteArray> = "tIME" to byteArrayOf(0x07, 0xEA.toByte(), 12, 5, 10, 0, 0)

/** A critical chunk no PNG defines: no decoder could skip it, so the file cannot be cleaned. */
internal val unknownCritical: Pair<String, ByteArray> = "ABCD" to ByteArray(2)

/**
 * The platform's picker: answers [answer] — a destination, `null` for a cancel — or throws [failure] as a picker
 * that cannot be shown does. Every list of items it was asked about is kept in [asked].
 */
internal class FakeExportPicker(
    var answer: ExportDestination? = FakeExportDestination(),
    var failure: Throwable? = null,
) : ExportPicker {
    val asked = mutableListOf<List<ExportItem>>()

    override suspend fun pickDestination(items: List<ExportItem>): ExportDestination? {
        asked += items
        failure?.let { throw it }
        return answer
    }
}

/** What the fake destination's platform throws when its disk is full — the one failure it names. */
internal class DiskFull : IOException("no space left")

/**
 * The folder an export writes into, in memory. Per file name: [createFailures] answers a create with that
 * error; [writeFailures] lets that many bytes in, then throws the failure; [closeFailures] throws its failure
 * when the file is closed (a last buffered write that did not fit); [refusesDelete] answers a delete with
 * `false`. Every file made is kept in [files], in order, deleted or not.
 */
internal class FakeExportDestination(
    private val createFailures: Map<String, VaultError> = emptyMap(),
    private val writeFailures: Map<String, Pair<Long, Throwable>> = emptyMap(),
    private val closeFailures: Map<String, Throwable> = emptyMap(),
    private val refusesDelete: Set<String> = emptySet(),
) : ExportDestination {
    val files = mutableListOf<FakeExportFile>()

    /** Every name a create was asked for, in order. */
    val asked = mutableListOf<String>()

    var closes = 0
        private set

    fun file(name: String): FakeExportFile = files.single { it.name == name }

    override fun create(item: ExportItem): Outcome<ExportFile> {
        asked += item.name
        val failure = createFailures[item.name]
        if (failure != null) return Outcome.Err(failure)
        val file =
            FakeExportFile(
                item.name,
                writeFailures[item.name],
                closeFailures[item.name],
                item.name in refusesDelete,
            )
        files += file
        return Outcome.Ok(file)
    }

    override fun failureOf(error: Throwable): VaultError =
        if (error is DiskFull) VaultError.Storage.Full else VaultError.Io(error)

    override fun close() {
        closes++
    }
}

/**
 * One share's copies, held in a [FakeExportDestination] the write fills as it fills any; the hand-off answers
 * [answer] — or, while [sheet] is set, waits on it, as a sheet the user has not answered yet. Counts every hand-off
 * asked for, each with the keep it was given, and every [discard].
 */
internal class FakePendingShare(
    val destination: FakeExportDestination = FakeExportDestination(),
    var answer: Handoff = Handoff.Picked,
    var sheet: CompletableDeferred<Handoff>? = null,
) : PendingShare,
    ExportDestination by destination {
    var shares = 0
        private set
    var opens = 0
        private set
    var discards = 0
        private set

    /** The keep each hand-off was given, in order. */
    val keeps = mutableListOf<Duration>()

    override suspend fun share(keepFor: Duration): Handoff {
        shares++
        keeps += keepFor
        return sheet?.await() ?: answer
    }

    override suspend fun openIn(keepFor: Duration): Handoff {
        opens++
        keeps += keepFor
        return sheet?.await() ?: answer
    }

    override fun discard() {
        discards++
    }
}

/**
 * The app's hand-off: [room] answers every free-space question; each share it made is kept in [made], built by
 * [newPending] (a test sets it to shape the next share).
 */
internal class FakeShareHandoff(
    var room: Boolean = true,
    override val offersKeepChoice: Boolean = true,
    override val earlierCopiesKept: Boolean = false,
    var newPending: () -> FakePendingShare = { FakePendingShare() },
) : ShareHandoff {
    val made = mutableListOf<FakePendingShare>()

    /** Every list of sizes asked about, in order. */
    val roomAsked = mutableListOf<List<Long>>()

    override fun hasRoomFor(sizes: List<Long>): Boolean {
        roomAsked += sizes
        return room
    }

    override fun newShare(): PendingShare = newPending().also { made += it }
}

/** One file of a [FakeExportDestination]. */
internal class FakeExportFile(
    val name: String,
    private val failure: Pair<Long, Throwable>?,
    private val closeFailure: Throwable?,
    private val refusesDelete: Boolean,
) : ExportFile {
    private val written = Buffer()

    /** What reached the file. */
    val bytes: ByteArray get() = written.copy().readByteArray()

    var closed = false
        private set
    var deleted = false
        private set
    var deleteAsks = 0
        private set

    override val sink: RawSink =
        object : RawSink {
            override fun write(
                source: Buffer,
                byteCount: Long,
            ) {
                check(!closed) { "written after it was closed" }
                val limit = failure?.first ?: Long.MAX_VALUE
                val room = minOf(byteCount, limit - written.size)
                written.write(source, room)
                if (room < byteCount) throw failure!!.second
            }

            override fun flush() = Unit

            override fun close() {
                closed = true
                if (closeFailure != null) throw closeFailure
            }
        }

    override fun delete(): Boolean {
        deleteAsks++
        closed = true
        deleted = !refusesDelete
        return deleted
    }
}
