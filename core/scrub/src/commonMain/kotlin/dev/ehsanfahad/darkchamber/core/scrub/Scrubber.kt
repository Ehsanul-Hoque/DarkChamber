package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlinx.io.Buffer
import kotlinx.io.EOFException
import kotlinx.io.IOException
import kotlinx.io.RawSink

/**
 * Removes the details a photo, image or video carries about where, when and with what it was made, without
 * touching its picture or sound.
 *
 * Two steps, so a caller can show what will be removed before anything is written: [plan] reads only the
 * file's metadata structure and says what cleaning it means, and [apply] streams the whole file through
 * that plan into a sink, in bounded memory.
 */
object Scrubber {
    /** How much of the file [apply] holds at once, whatever the file's size. */
    internal const val COPY_BUFFER: Int = 64 * 1024

    /**
     * Reads [source]'s structure and answers whether it can be cleaned, and how. A failed read is returned
     * as the source reported it.
     *
     * The format comes from the bytes alone. JPEG, PNG and HEIF images are cleaned; movies are recognised but not
     * cleaned yet, so they answer "not cleaned" — what any format the scrubber does not handle gets — and nothing
     * leaves described as cleaned without a plan.
     */
    fun plan(source: ScrubSource): Outcome<ScrubAnswer> = plan(source, ScrubLimits())

    /**
     * [plan] under [limits], scanning [scanBuffer] bytes at a time where a format is read end to end.
     *
     * A failed recognition returns where it is found, so detekt's return count is suppressed.
     */
    @Suppress("ReturnCount")
    internal fun plan(
        source: ScrubSource,
        limits: ScrubLimits,
        scanBuffer: Int = SCAN_BUFFER,
    ): Outcome<ScrubAnswer> {
        val recognition =
            when (val recognised = recognise(source, limits)) {
                is Outcome.Err -> return recognised
                is Outcome.Ok -> recognised.value
            }
        return when (recognition) {
            Recognition.Is(ScrubFormat.Jpeg) -> {
                reading(source, limits, onProblem = { ScrubAnswer.CouldNotClean(it) }) { reader ->
                    ScrubAnswer.Cleanable(reader.planJpeg(scanBuffer))
                }
            }

            Recognition.Is(ScrubFormat.Png) -> {
                reading(source, limits, onProblem = { ScrubAnswer.CouldNotClean(it) }) { reader ->
                    ScrubAnswer.Cleanable(reader.planPng(scanBuffer))
                }
            }

            Recognition.Is(ScrubFormat.Heif) -> {
                reading(source, limits, onProblem = { ScrubAnswer.CouldNotClean(it) }) { reader ->
                    ScrubAnswer.Cleanable(reader.planHeif())
                }
            }

            is Recognition.Is, Recognition.NotCleaned -> {
                Outcome.Ok(ScrubAnswer.NotCleaned)
            }

            is Recognition.Damaged -> {
                Outcome.Ok(ScrubAnswer.CouldNotClean(recognition.reason))
            }
        }
    }

    /** How much of the file a plan reads at once where it must read every byte (a JPEG's image data). */
    internal const val SCAN_BUFFER: Int = 64 * 1024

    /**
     * Streams [source] into [sink] front to back with [plan]'s edits applied. A failed read is returned as
     * the source reported it; what reached [sink] by then is the caller's to discard. The sink is flushed,
     * never closed — it belongs to the caller.
     *
     * A refused plan and each failed read return where they are found, so detekt's return count is suppressed.
     */
    @Suppress("ReturnCount")
    fun apply(
        plan: ScrubPlan,
        source: ScrubSource,
        sink: RawSink,
    ): Outcome<Unit> {
        invalidEdit(plan.edits, source.length)?.let { problem ->
            return Outcome.Err(VaultError.Unexpected(IllegalArgumentException(problem)))
        }
        val chunk = ByteArray(COPY_BUFFER)
        val out = Buffer()
        return try {
            var position = 0L
            for (edit in plan.edits) {
                copy(source, position, edit.start, chunk, out, sink)?.let { return it }
                emit(edit.replacement, edit.replacement.size, out, sink)
                position = edit.end
            }
            copy(source, position, source.length, chunk, out, sink)?.let { return it }
            sink.flush()
            Outcome.Ok(Unit)
        } catch (e: IOException) {
            Outcome.Err(VaultError.Io(e))
        } finally {
            // The file's own bytes passed through here.
            chunk.fill(0)
            out.clear()
        }
    }

    /**
     * Why [edits] cannot be applied to a file of [length] bytes, or null when they can: each inside the file,
     * none ending before it starts, and each starting at or after the previous one's end (so they are in file
     * order and never overlap). A plan that breaks this is a defect in the planner, refused before a byte is
     * written so it can never produce a half-cleaned file. Numbers only — never the file's bytes.
     *
     * Each problem returns where it is found, so detekt's return count is suppressed.
     */
    @Suppress("ReturnCount")
    private fun invalidEdit(
        edits: List<ScrubEdit>,
        length: Long,
    ): String? {
        var previousEnd = 0L
        edits.forEachIndexed { i, edit ->
            when {
                edit.start < previousEnd -> return "edit $i starts at ${edit.start}, before $previousEnd"
                edit.end < edit.start -> return "edit $i ends at ${edit.end}, before its start ${edit.start}"
                edit.end > length -> return "edit $i ends at ${edit.end}, past the file's $length bytes"
            }
            previousEnd = edit.end
        }
        return null
    }

    /**
     * Copies [from] until [until] of [source] into [sink]; a failed or short read is returned as an error, where
     * it is found — so detekt's return count is suppressed.
     */
    @Suppress("ReturnCount")
    private fun copy(
        source: ScrubSource,
        from: Long,
        until: Long,
        chunk: ByteArray,
        out: Buffer,
        sink: RawSink,
    ): Outcome.Err? {
        var position = from
        while (position < until) {
            val want = minOf(chunk.size.toLong(), until - position).toInt()
            val read =
                when (val got = source.readAt(position, chunk, 0, want)) {
                    is Outcome.Err -> return got
                    is Outcome.Ok -> got.value
                }
            if (read == ScrubSource.END || read == 0) {
                return Outcome.Err(VaultError.Io(EOFException("source ended at $position of ${source.length}")))
            }
            emit(chunk, read, out, sink)
            position += read
        }
        return null
    }

    private fun emit(
        bytes: ByteArray,
        count: Int,
        out: Buffer,
        sink: RawSink,
    ) {
        if (count == 0) return
        out.write(bytes, 0, count)
        sink.write(out, count.toLong())
    }
}
