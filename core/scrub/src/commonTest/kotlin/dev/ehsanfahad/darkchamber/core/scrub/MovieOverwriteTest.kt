package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A movie is cleaned in place: its chunk offsets are absolute, so nothing may change size. Metadata boxes become
 * `free` boxes of the same size with their content zeroed, and the header times are zeroed. Every expected file here
 * is built from positions in an outside reading of the fixture (`movie-boxes.py`), never from the plan.
 */
class MovieOverwriteTest {
    private val unknownBlock: Outcome<ScrubAnswer> =
        Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.UnknownBlock))

    /**
     * [bytes] with the box at [start]…[end] made a `free` box: its size kept — and a 64-bit size when [large] — and
     * everything after it zeroed, a `uuid` box's extended type included.
     */
    private fun freed(
        bytes: ByteArray,
        start: Int,
        end: Int,
        large: Boolean = false,
    ): ByteArray =
        bytes.renamed(start, "free").also {
            it.fill(0, start + if (large) 16 else 8, end)
        }

    /** [bytes] with [count] bytes zeroed from each of [at]. */
    private fun zeroed(
        bytes: ByteArray,
        count: Int,
        vararg at: Int,
    ): ByteArray = bytes.copyOf().also { copy -> at.forEach { copy.fill(0, it, it + count) } }

    @Test
    fun `the movie's user data becomes a free box of the same size`() {
        val clip = Fixtures.bytes("clip.mp4")
        assertContentEquals(freed(clip, 2136, 2233), cleaned(clip))
    }

    @Test
    fun `the movie's metadata box becomes a free box beside its user data`() {
        val keys = movie("keys.mp4")
        assertContentEquals(freed(freed(keys, 760, 857), 857, 1293), cleaned(keys))
    }

    @Test
    fun `a track's user data becomes a free box`() {
        val tracks = movie("tracks.mov")
        assertContentEquals(freed(freed(tracks, 4960, 4981), 4981, 5013), cleaned(tracks))
    }

    @Test
    fun `an XMP box at the top level becomes a free box`() {
        val xmp = movie("xmp.mp4")
        assertContentEquals(freed(freed(xmp, 760, 857), 857, 3864), cleaned(xmp))
    }

    @Test
    fun `an XMP box inside the movie box becomes a free box`() {
        val xmp = movie("uuid-xmp-moov.mp4")
        assertContentEquals(freed(freed(xmp, 2136, 2233), 2233, 2459), cleaned(xmp))
    }

    @Test
    fun `user data and metadata boxes at the top level become free boxes`() {
        // Appended after clip.mp4's last byte (2233), so no offset moves.
        val clip = Fixtures.bytes("clip.mp4")
        val udta = isoBox("udta", isoBox("loci", ByteArray(4)))
        val meta = isoBox("meta", ByteArray(12))
        val tagged = clip + udta + meta
        val end = 2233 + udta.size
        assertContentEquals(freed(freed(freed(tagged, 2136, 2233), 2233, end), end, tagged.size), cleaned(tagged))
    }

    @Test
    fun `a box with a 64-bit size keeps it`() {
        val large = movie("udta-large.mp4")
        assertContentEquals(freed(large, 2136, 2241, large = true), cleaned(large))
    }

    @Test
    fun `header times are zeroed`() {
        val times = movie("times.mp4")
        assertContentEquals(zeroed(freed(times, 2136, 2233), 8, 1436, 1552, 1688), cleaned(times))
    }

    @Test
    fun `64-bit header times are zeroed`() {
        val times = movie("times-v1.mp4")
        assertContentEquals(zeroed(freed(times, 2172, 2269), 16, 1436, 1564, 1712), cleaned(times))
    }

    @Test
    fun `a turned track keeps its matrix`() {
        val rotated = movie("rotated.mp4")
        assertContentEquals(freed(rotated, 2136, 2233), cleaned(rotated))
    }

    @Test
    fun `a movie with nothing to remove is left as it is`() {
        val plan = cleanablePlan(Fixtures.bytes("clip.3gp"))
        assertEquals(emptyList(), plan.edits)
    }

    @Test
    fun `a large metadata box is zeroed in pieces no larger than the copy buffer`() {
        val big = movie("xmp-big.mp4")
        val out = cleaned(big)
        assertContentEquals(freed(freed(big, 760, 857), 857, 73745), out)
        assertTrue(cleanablePlan(big).edits.all { it.replacement.size <= Scrubber.COPY_BUFFER })
    }

    @Test
    fun `an unknown box in the movie box is refused`() {
        assertEquals(unknownBlock, planOf(movie("refused/uuid-moov.mp4")))
    }

    @Test
    fun `an unknown box in a track is refused`() {
        assertEquals(unknownBlock, planOf(movie("refused/uuid-trak.mp4")))
    }

    @Test
    fun `an unknown box at the top level is refused`() {
        assertEquals(unknownBlock, planOf(movie("refused/uuid-top.mp4")))
    }

    @Test
    fun `a top-level box no list names is refused`() {
        // A box after the movie, of a type the cleaner knows nothing about: it would leave as it is.
        assertEquals(unknownBlock, planOf(Fixtures.bytes("clip.mp4") + isoBox("mpvd", ByteArray(8))))
    }

    @Test
    fun `the other top-level boxes a movie may hold leave it cleanable`() {
        // Padding, QuickTime's preview pointer, and a fragmented file's indexes and reference time; ftyp, moov, mdat,
        // free, wide, moof and mfra are in the fixtures, and udta, meta and XMP's uuid have tests of their own.
        for (type in listOf("skip", "pnot", "sidx", "styp", "prft")) {
            val bytes = Fixtures.bytes("clip.mp4") + isoBox(type, ByteArray(8))
            assertEquals(ScrubFormat.Movie, cleanablePlan(bytes).format, type)
        }
    }

    @Test
    fun `a header too short for its times is refused`() {
        val fits = movieOf(movieHeader(version = 0, bodySize = 12))
        assertEquals(ScrubFormat.Movie, cleanablePlan(fits).format)
        assertEquals(malformed, planOf(movieOf(movieHeader(version = 0, bodySize = 11))))
        assertEquals(ScrubFormat.Movie, cleanablePlan(movieOf(movieHeader(version = 1, bodySize = 20))).format)
        assertEquals(malformed, planOf(movieOf(movieHeader(version = 1, bodySize = 19))))
    }

    @Test
    fun `a header of an unknown version is refused`() {
        assertEquals(malformed, planOf(movieOf(movieHeader(version = 2, bodySize = 100))))
    }

    private val malformed: Outcome<ScrubAnswer> = Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.Malformed))

    /**
     * A movie holding only a `moov` with [children] and no track, then a `free` box — so a read running past a short
     * header stays inside the file, and only the header's own length check can refuse it.
     */
    private fun movieOf(vararg children: ByteArray): ByteArray =
        isoBox("moov", children.fold(ByteArray(0)) { acc, child -> acc + child } + isoBox("free", ByteArray(16)))

    /** An `mvhd` of [version] whose body is [bodySize] bytes, version byte included. */
    private fun movieHeader(
        version: Int,
        bodySize: Int,
    ): ByteArray = isoBox("mvhd", ByteArray(bodySize).also { it[0] = version.toByte() })
}
