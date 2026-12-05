package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlinx.io.Buffer
import kotlinx.io.EOFException
import kotlinx.io.IOException
import kotlinx.io.RawSink

/**
 * A plan applied to a file pushed through it front to back: whatever writes the file here — the vault
 * decrypting an item, chunk by chunk — gets the cleaned file written to the sink behind it, in bounded memory.
 * Kept bytes move straight from the writer's buffer to [sink]'s; dropped ones are skipped; an edit's
 * replacement is written when the file reaches the edit's start, however the writes are cut.
 *
 * Made by [Scrubber.applying], which has already checked the plan against [length]. The file must arrive
 * whole and in order: a byte past [length] is refused with an [IOException], and [finish] says whether
 * every byte came. What reached [sink] before a failure is the caller's to discard.
 */
class ScrubbingSink internal constructor(
    plan: ScrubPlan,
    private val length: Long,
    private val sink: RawSink,
) : RawSink {
    private val edits = plan.edits

    /** How much of the file has arrived. */
    private var position = 0L

    /** The first edit not yet finished with. */
    private var next = 0

    /** Whether [next]'s replacement has been written. */
    private var replaced = false

    override fun write(
        source: Buffer,
        byteCount: Long,
    ) {
        var remaining = byteCount
        while (remaining > 0) {
            val edit = edits.getOrNull(next)
            if (edit != null && position >= edit.start) {
                val skipped = minOf(remaining, edit.end - position)
                enterEdit(edit)
                source.skip(skipped)
                position += skipped
                remaining -= skipped
                leaveEditIfDone(edit)
            } else {
                val kept = minOf(remaining, (edit?.start ?: length) - position)
                if (kept <= 0) throw IOException("more than the file's $length bytes arrived")
                sink.write(source, kept)
                position += kept
                remaining -= kept
            }
        }
    }

    private fun enterEdit(edit: ScrubEdit) {
        if (replaced) return
        replaced = true
        val out = Buffer()
        out.write(edit.replacement)
        sink.write(out, out.size)
    }

    private fun leaveEditIfDone(edit: ScrubEdit) {
        if (position < edit.end) return
        next++
        replaced = false
    }

    override fun flush() = sink.flush()

    /**
     * Ends the file: writes what the plan adds at its very end and flushes [sink]. An error, with nothing
     * more written, when fewer than [length] bytes arrived — a short file is not a shorter clean one.
     */
    fun finish(): Outcome<Unit> {
        if (position != length) {
            return Outcome.Err(VaultError.Io(EOFException("the file ended at $position of $length bytes")))
        }
        return try {
            while (next < edits.size) {
                val edit = edits[next]
                enterEdit(edit)
                leaveEditIfDone(edit)
            }
            sink.flush()
            Outcome.Ok(Unit)
        } catch (e: IOException) {
            Outcome.Err(VaultError.Io(e))
        }
    }

    /** Nothing to release: [sink] belongs to the caller, who closes it. */
    override fun close() = Unit
}
