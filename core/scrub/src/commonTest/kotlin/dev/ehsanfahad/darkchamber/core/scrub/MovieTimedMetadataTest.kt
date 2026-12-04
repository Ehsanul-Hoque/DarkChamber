package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A track that carries details over time — location, sensor readings, the time of day — keeps them in its samples,
 * which cleaning in place cannot reach, so such a movie cannot be cleaned. Positions in `tracks.mov` are from an
 * outside reading (`movie-boxes.py`): its second track's handler starts at 4391 (handler type at +16), `minf` at 4436,
 * `stbl` at 4540, and `stsd` at 4548 (first sample entry's type at +20).
 */
class MovieTimedMetadataTest {
    private val timed: Outcome<ScrubAnswer> =
        Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.TimedMetadataTrack))

    private val malformed: Outcome<ScrubAnswer> = Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.Malformed))

    private val tracks: ByteArray get() = movie("tracks.mov")

    @Test
    fun `a track with a metadata handler is refused`() {
        assertEquals(timed, planOf(movie("refused/timed-meta.mp4")))
    }

    @Test
    fun `each sample entry type that carries metadata is refused`() {
        listOf("gpmd", "camm", "mebx", "metx", "mett", "urim").forEach { type ->
            assertEquals(timed, planOf(movie("refused/timed-$type.mp4")), type)
        }
    }

    @Test
    fun `a timecode track is refused`() {
        assertEquals(timed, planOf(movie("refused/timecode.mov")))
    }

    @Test
    fun `a timecode handler alone is refused`() {
        assertEquals(timed, planOf(tracks.written(4391 + 16, "tmcd")))
    }

    @Test
    fun `a timecode sample entry alone is refused`() {
        assertEquals(timed, planOf(tracks.written(4548 + 20, "tmcd")))
    }

    @Test
    fun `a metadata sample entry after an ordinary one is refused`() {
        assertEquals(ScrubFormat.Movie, cleanablePlan(movieWithTrack("soun", "mp4a", "mp4a")).format)
        assertEquals(timed, planOf(movieWithTrack("soun", "mp4a", "gpmd")))
    }

    @Test
    fun `a track without its media information is refused`() {
        assertEquals(malformed, planOf(tracks.renamed(4436, "minX")))
    }

    @Test
    fun `a track without its sample table is refused`() {
        assertEquals(malformed, planOf(tracks.renamed(4540, "stbX")))
    }

    @Test
    fun `a track without its sample descriptions is refused`() {
        assertEquals(malformed, planOf(tracks.renamed(4548, "stsX")))
    }

    /** This array with [text]'s bytes written at [at]. */
    private fun ByteArray.written(
        at: Int,
        text: String,
    ): ByteArray = copyOf().also { text.encodeToByteArray().copyInto(it, at) }

    private fun fullBox(
        type: String,
        body: ByteArray,
    ): ByteArray = isoBox(type, ByteArray(4) + body)

    /** A movie of one track whose handler is [handler] and whose sample entries are of [entries]' types. */
    private fun movieWithTrack(
        handler: String,
        vararg entries: String,
    ): ByteArray {
        val count = byteArrayOf(0, 0, 0, entries.size.toByte())
        val descriptions = fullBox("stsd", entries.fold(count) { acc, type -> acc + isoBox(type, ByteArray(8)) })
        val hdlr = fullBox("hdlr", ByteArray(4) + handler.encodeToByteArray() + ByteArray(13))
        val mdia = isoBox("mdia", fullBox("mdhd", ByteArray(20)) + hdlr + isoBox("minf", isoBox("stbl", descriptions)))
        return isoBox("moov", fullBox("mvhd", ByteArray(96)) + isoBox("trak", fullBox("tkhd", ByteArray(80)) + mdia))
    }
}
