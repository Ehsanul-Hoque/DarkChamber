package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** [recognise]: a file's format from its bytes alone. Every fixture is tool-made (fixtures/README.md). */
class RecognitionTest {
    private fun recognised(bytes: ByteArray): Outcome<Recognition> = recognise(ArraySource(bytes))

    private fun fixture(name: String): Outcome<Recognition> = recognised(Fixtures.bytes(name))

    private fun isFormat(format: ScrubFormat): Outcome<Recognition> = Outcome.Ok(Recognition.Is(format))

    private val notCleaned: Outcome<Recognition> = Outcome.Ok(Recognition.NotCleaned)

    @Test
    fun `a JPEG is recognised by its signature`() {
        assertEquals(isFormat(ScrubFormat.Jpeg), fixture("photo.jpg"))
    }

    @Test
    fun `a PNG is recognised by its signature`() {
        assertEquals(isFormat(ScrubFormat.Png), fixture("photo.png"))
    }

    @Test
    fun `a PNG under a JPEG name is a PNG`() {
        // The source has no name to read; the fixture's name is the point: the bytes decide.
        assertEquals(isFormat(ScrubFormat.Png), fixture("png-named.jpg"))
    }

    @Test
    fun `text is not cleaned`() {
        assertEquals(notCleaned, recognised("Just some notes, no metadata.".encodeToByteArray()))
    }

    @Test
    fun `an empty file is not cleaned`() {
        assertEquals(notCleaned, recognised(ByteArray(0)))
    }

    @Test
    fun `the start of a JPEG signature alone is not a JPEG`() {
        assertEquals(notCleaned, recognised(Fixtures.bytes("photo.jpg").copyOf(2)))
    }

    @Test
    fun `a PNG signature with one byte changed is not a PNG`() {
        val png = Fixtures.bytes("photo.png").also { it[7] = 0 }
        assertEquals(notCleaned, recognised(png))
    }

    @Test
    fun `every movie and MP4-family audio fixture is a movie whatever brand it claims`() {
        listOf("clip.mp4", "clip-iso5.mp4", "clip-avc1.mp4", "clip.mov", "old-qt.mov", "clip.3gp", "audio.m4a")
            .forEach { assertEquals(isFormat(ScrubFormat.Movie), fixture(it), it) }
    }

    @Test
    fun `a HEIC photo is a HEIF image`() {
        assertEquals(isFormat(ScrubFormat.Heif), fixture("photo.heic"))
    }

    @Test
    fun `an AVIF image is not cleaned although it is a HEIF-family file`() {
        assertEquals(notCleaned, fixture("photo.avif"))
    }

    /** [bytes] with the first occurrence of the four-character [from] replaced by [to] — a box renamed in place. */
    private fun renamed(
        bytes: ByteArray,
        from: String,
        to: String,
    ): ByteArray {
        val at = bytes.indexOf(from)
        require(at >= 0) { "$from not found" }
        to.encodeToByteArray().copyInto(bytes, at)
        return bytes
    }

    private fun ByteArray.indexOf(type: String): Int {
        val wanted = type.encodeToByteArray()
        return (0..size - wanted.size).firstOrNull { i -> wanted.indices.all { this[i + it] == wanted[it] } } ?: -1
    }

    @Test
    fun `a file holding both a movie and a HEIF image is not cleaned`() {
        val clip = Fixtures.bytes("clip.mp4")
        val moov = clip.copyOfRange(1416, clip.size)
        assertEquals(notCleaned, recognised(Fixtures.bytes("photo.heic") + moov))
    }

    @Test
    fun `a box file with neither a movie nor a HEIF image is not cleaned`() {
        // ffmpeg's ftyp and free boxes and nothing else.
        assertEquals(notCleaned, recognised(Fixtures.bytes("clip.mp4").copyOf(40)))
    }

    @Test
    fun `a meta box whose handler is not pict is not a HEIF image`() {
        assertEquals(notCleaned, recognised(renamed(Fixtures.bytes("photo.heic"), "pict", "mdir")))
    }

    @Test
    fun `a file whose first box is of a kind the scrubber does not know is not cleaned`() {
        // The first box is the only gate: a JPEG 2000 or JPEG XL container starts with its own signature box.
        val bytes = Fixtures.bytes("photo.heic").also { renamed(it, "ftyp", "jP  ") }
        assertEquals(notCleaned, recognised(bytes))
    }

    @Test
    fun `a movie cut short is damaged`() {
        assertEquals(
            Outcome.Ok(Recognition.Damaged(CouldNotCleanReason.Malformed)),
            recognised(Fixtures.bytes("clip.mp4").copyOf(1000)),
        )
    }

    @Test
    fun `a HEIF image with no primary item is damaged`() {
        val heic = renamed(Fixtures.bytes("photo.heic"), "pitm", "free")
        assertEquals(Outcome.Ok(Recognition.Damaged(CouldNotCleanReason.Malformed)), recognised(heic))
    }

    @Test
    fun `a HEIF image whose primary item is not listed is damaged`() {
        val heic = Fixtures.bytes("photo.heic")
        // pitm's body: version and flags, then a 16-bit item id (1). Point it at item 9, which iinf does not list.
        heic[heic.indexOf("pitm") + 9] = 9
        assertEquals(Outcome.Ok(Recognition.Damaged(CouldNotCleanReason.Malformed)), recognised(heic))
    }

    @Test
    fun `an item entry too old to carry an item type cannot name the primary item`() {
        // infe versions 0 and 1 have no item type field, so the picture's kind cannot be told.
        val heic = Fixtures.bytes("photo.heic")
        heic[heic.indexOf("infe") + 4] = 1
        assertEquals(Outcome.Ok(Recognition.Damaged(CouldNotCleanReason.Malformed)), recognised(heic))
    }

    @Test
    fun `a source that answers no bytes is an error and not a wait for ever`() {
        val result = recognise(GeneratedSource(1000, answersZero = true))
        assertTrue(result is Outcome.Err, "was $result")
    }

    @Test
    fun `a read the source refuses is returned as the source's own error`() {
        val stopped = VaultError.Io(IllegalStateException("the vault locked"))
        assertEquals(
            Outcome.Err(stopped),
            recognise(ArraySource(Fixtures.bytes("clip.mp4"), failFrom = 1416, failure = stopped)),
        )
    }
}
