package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Walking a movie's boxes and refusing one whose structure breaks the format. Positions are from an outside reading
 * of the fixtures (`movie-boxes.py`): in `clip.mp4`, `moov` is bytes 1416–2233, its `mvhd` starts at 1424, the track
 * at 1532 with `tkhd` at 1540 and `mdia` at 1668, which holds `mdhd` at 1676, `hdlr` at 1708 and `minf` at 1753.
 */
class MovieStructureTest {
    private val clip: ByteArray get() = Fixtures.bytes("clip.mp4")

    private val malformed: Outcome<ScrubAnswer> = Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.Malformed))

    private val overLimit: Outcome<ScrubAnswer> =
        Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded))

    @Test
    fun `every movie fixture can be cleaned`() {
        movieFixtures.forEach { name ->
            assertEquals(ScrubFormat.Movie, cleanablePlan(Fixtures.bytes(name)).format, name)
        }
    }

    @Test
    fun `a movie with two movie boxes is refused`() {
        assertEquals(malformed, planOf(clip + clip.copyOfRange(1416, 2233)))
    }

    @Test
    fun `a movie without its movie header is refused`() {
        assertEquals(malformed, planOf(clip.renamed(1424, "mvhX")))
    }

    @Test
    fun `a track without its track header is refused`() {
        assertEquals(malformed, planOf(clip.renamed(1540, "tkhX")))
    }

    @Test
    fun `a track without its media box is refused`() {
        assertEquals(malformed, planOf(clip.renamed(1668, "mdiX")))
    }

    @Test
    fun `a media box without its media header is refused`() {
        assertEquals(malformed, planOf(clip.renamed(1676, "mdhX")))
    }

    @Test
    fun `a media box without its handler is refused`() {
        assertEquals(malformed, planOf(clip.renamed(1708, "hdlX")))
    }

    @Test
    fun `a zero word ends only a user data list`() {
        // Four zero bytes at the end of clip.mp4's moov (1416–2233, the file's last box), its size grown to match.
        val size = 2233 - 1416 + 4
        val padded = clip + ByteArray(4)
        byteArrayOf(0, 0, (size shr 8).toByte(), size.toByte()).copyInto(padded, 1416)
        assertEquals(malformed, planOf(padded))
    }

    @Test
    fun `nesting deeper than the limit is refused`() {
        // The deepest boxes read are a track's sample descriptions: moov, trak, mdia, minf, stbl, stsd, then level 6.
        assertEquals(ScrubFormat.Movie, cleanablePlan(clip, limits = ScrubLimits(maxDepth = 6)).format)
        assertEquals(overLimit, planOf(clip, ScrubLimits(maxDepth = 5)))
    }

    @Test
    fun `every box read counts against the parts limit`() {
        // 4 at the top; mvhd, trak, udta; tkhd, edts, mdia; mdhd, hdlr, minf; vmhd, dinf, stbl; six in stbl; one
        // sample description; meta in udta; hdlr and ilst in meta; one item — 27.
        assertEquals(ScrubFormat.Movie, cleanablePlan(clip, limits = ScrubLimits(maxParts = 27)).format)
        assertEquals(overLimit, planOf(clip, ScrubLimits(maxParts = 26)))
    }
}
