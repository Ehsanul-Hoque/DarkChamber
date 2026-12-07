package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError

/**
 * The limits the scrubber sets on a file it has never seen. Every file it reads is untrusted — it could have
 * been made to send a parser round in circles or down a structure thousands deep — so these bound the work,
 * and a file past one is "couldn't clean", never a crash or a hang.
 */
internal class ScrubLimits(
    /** How deep boxes may nest. A real movie's deepest metadata sits around eight levels down. */
    val maxDepth: Int = 16,
    /** How many parts — boxes, segments or chunks — one file may hold across every level the scrubber walks. */
    val maxParts: Int = 50_000,
    /** The most bytes of one block a plan reads to name what it holds (a PNG text or Exif chunk). */
    val maxRead: Int = MAX_READ,
)

/** 4 MiB: far more than a phone's text or Exif chunk, far less than a picture's data. */
private const val MAX_READ = 4 * 1024 * 1024

/** A structure the scrubber will not clean: thrown inside the module, answered as "couldn't clean". */
internal class ScrubProblem(
    val reason: CouldNotCleanReason,
) : Exception()

/** The source refused a read (a lock, an integrity failure): thrown inside the module, returned as itself. */
internal class SourceFailed(
    val error: VaultError,
) : Exception()

/** Reads exact byte ranges of a [ScrubSource], counting the work against [limits]. */
internal class ScrubReader(
    private val source: ScrubSource,
    val limits: ScrubLimits = ScrubLimits(),
) {
    val length: Long get() = source.length

    private var partsSeen = 0

    /**
     * Exactly [count] bytes at [position]; a range outside the file is [CouldNotCleanReason.Malformed]. Checked
     * before the array is made: a negative count, or one larger than the file, never reaches the allocation.
     */
    fun bytes(
        position: Long,
        count: Int,
    ): ByteArray {
        ensureWellFormed(position >= 0 && count >= 0 && position + count <= length)
        return ByteArray(count).also { bytes(position, count, it, 0) }
    }

    /** Exactly [count] bytes at [position] into [into] from [offset] — so pieces of the file can fill one array. */
    fun bytes(
        position: Long,
        count: Int,
        into: ByteArray,
        offset: Int,
    ) {
        ensureWellFormed(position >= 0 && count >= 0 && position + count <= length)
        var done = 0
        while (done < count) {
            val read =
                when (val got = source.readAt(position + done, into, offset + done, count - done)) {
                    is Outcome.Err -> throw SourceFailed(got.error)
                    is Outcome.Ok -> got.value
                }
            // The source said it was this long; ending sooner is the source's fault, not the structure's.
            if (read <= 0) throw SourceFailed(VaultError.Io(IllegalStateException("source ended early")))
            done += read
        }
    }

    /** Counts one more box, segment or chunk against [ScrubLimits.maxParts]. */
    fun countPart() {
        if (++partsSeen > limits.maxParts) throw ScrubProblem(CouldNotCleanReason.LimitExceeded)
    }
}

/**
 * Runs [block] over a reader of [source]: a [ScrubProblem] becomes [onProblem]'s answer, and a [SourceFailed]
 * becomes the source's own error, unchanged.
 *
 * An index or argument error is what an offset or size taken from an untrusted file turns into when a check was
 * missed: the walk met a structure it could not follow, so it is answered as [CouldNotCleanReason.Malformed] —
 * never a crash, and never a file described as cleaned. Nothing else is caught: a cancellation still ends the
 * caller's work.
 */
internal fun <T> reading(
    source: ScrubSource,
    limits: ScrubLimits,
    onProblem: (CouldNotCleanReason) -> T,
    block: (ScrubReader) -> T,
): Outcome<T> =
    try {
        Outcome.Ok(block(ScrubReader(source, limits)))
    } catch (problem: ScrubProblem) {
        Outcome.Ok(onProblem(problem.reason))
    } catch (failed: SourceFailed) {
        Outcome.Err(failed.error)
    } catch (_: IndexOutOfBoundsException) {
        Outcome.Ok(onProblem(CouldNotCleanReason.Malformed))
    } catch (_: IllegalArgumentException) {
        Outcome.Ok(onProblem(CouldNotCleanReason.Malformed))
    }
