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
     * The format comes from the bytes alone: JPEG, PNG and HEIF images, and MP4-family and QuickTime movies and audio,
     * are cleaned; any other file answers "not cleaned".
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
            is Recognition.Is -> {
                reading(source, limits, onProblem = { ScrubAnswer.CouldNotClean(it) }) { reader ->
                    val plan =
                        when (recognition.format) {
                            ScrubFormat.Jpeg -> reader.planJpeg(scanBuffer)
                            ScrubFormat.Png -> reader.planPng(scanBuffer)
                            ScrubFormat.Heif -> reader.planHeif()
                            ScrubFormat.Movie -> reader.planMovie()
                        }
                    ScrubAnswer.Cleanable(plan)
                }
            }

            Recognition.NotCleaned -> {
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
     * The whole file is read, dropped ranges included, and pushed through [applying] — one place decides
     * what an edit does to the bytes, whichever way the file arrives.
     *
     * A refused plan and each failed read return where they are found, so detekt's return count is suppressed.
     */
    @Suppress("ReturnCount")
    fun apply(
        plan: ScrubPlan,
        source: ScrubSource,
        sink: RawSink,
    ): Outcome<Unit> {
        val scrubbing =
            when (val made = applying(plan, source.length, sink)) {
                is Outcome.Err -> return made
                is Outcome.Ok -> made.value
            }
        val chunk = ByteArray(COPY_BUFFER)
        val out = Buffer()
        return try {
            copy(source, chunk, out, scrubbing)?.let { return it }
            scrubbing.finish()
        } catch (e: IOException) {
            Outcome.Err(VaultError.Io(e))
        } finally {
            // The file's own bytes passed through here.
            chunk.fill(0)
            out.clear()
        }
    }

    /**
     * [plan] applied to a file of [length] bytes that is **pushed** through the answer front to back, the cleaned
     * file going on to [sink] — for a caller that cannot read the file by position, only stream it (the vault
     * decrypting an item checks each chunk, and the whole file, as it streams). Refuses a plan that cannot be
     * right for that length before a byte is written. [sink] is never closed — it belongs to the caller.
     */
    fun applying(
        plan: ScrubPlan,
        length: Long,
        sink: RawSink,
    ): Outcome<ScrubbingSink> =
        when (val problem = invalidEdit(plan.edits, length)) {
            null -> Outcome.Ok(ScrubbingSink(plan, length, sink))
            else -> Outcome.Err(VaultError.Unexpected(IllegalArgumentException(problem)))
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
     * Copies all of [source] into [sink] through [chunk] and [out]; a failed or short read is returned as an error,
     * where it is found — so detekt's return count is suppressed.
     */
    @Suppress("ReturnCount")
    private fun copy(
        source: ScrubSource,
        chunk: ByteArray,
        out: Buffer,
        sink: RawSink,
    ): Outcome.Err? {
        var position = 0L
        while (position < source.length) {
            val want = minOf(chunk.size.toLong(), source.length - position).toInt()
            val read =
                when (val got = source.readAt(position, chunk, 0, want)) {
                    is Outcome.Err -> return got
                    is Outcome.Ok -> got.value
                }
            if (read == ScrubSource.END || read == 0) {
                return Outcome.Err(VaultError.Io(EOFException("source ended at $position of ${source.length}")))
            }
            out.write(chunk, 0, read)
            sink.write(out, read.toLong())
            position += read
        }
        return null
    }
}
