package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Walking a PNG's chunks to IEND, and refusing one that breaks the format. Offsets in these tests are from
 * `png-chunks.py`'s listing of each fixture, an outside reading: `photo.png` is the signature, IHDR at 8, pHYs at
 * 33, IDAT at 54 and IEND at 168 (180 bytes); `icc.png` holds an iCCP from 54 to 2664, then IDAT and IEND at 2778.
 */
class PngStructureTest {
    private val photo: ByteArray get() = Fixtures.bytes("photo.png")

    private val malformed: Outcome<ScrubAnswer> = Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.Malformed))

    @Test
    fun `every PNG fixture can be cleaned`() {
        (pngFixtures + "photo.png").forEach { name ->
            assertEquals(ScrubFormat.Png, cleanablePlan(Fixtures.bytes(name)).format, name)
        }
    }

    @Test
    fun `a PNG holding nothing but its picture is left as it is`() {
        val plan = cleanablePlan(photo)
        assertEquals(emptyList(), plan.edits)
        assertEquals(emptySet(), plan.categories)
    }

    @Test
    fun `a PNG cut before the end of IEND cannot be cleaned`() {
        listOf(179, 172, 168, 100, 54, 40, 12, 8).forEach { size ->
            assertEquals(malformed, planOf(photo.copyOf(size)), "cut to $size bytes")
        }
    }

    @Test
    fun `a chunk claiming more bytes than the file holds cannot be cleaned`() {
        val idat = photo.also { it[56] = 0x10 } // IDAT's length becomes 0x1066
        assertEquals(malformed, planOf(idat))
        val iend = photo.also { it[171] = 1 } // IEND, the last chunk, claims one byte past the end
        assertEquals(malformed, planOf(iend))
    }

    @Test
    fun `a PNG whose first chunk is not IHDR cannot be cleaned`() {
        val physFirst =
            photo.copyOfRange(0, 8) + photo.copyOfRange(33, 54) + photo.copyOfRange(8, 33) +
                photo.copyOfRange(54, 180)
        assertEquals(malformed, planOf(physFirst))
    }

    @Test
    fun `a PNG with a second IHDR cannot be cleaned`() {
        assertEquals(malformed, planOf(inserted(photo, 33, photo.copyOfRange(8, 33))))
    }

    @Test
    fun `a chunk type that is not four letters cannot be cleaned`() {
        listOf(0x40, 0x5B, 0x60, 0x7B, 0x31).forEachIndexed { i, code ->
            val at = 37 + i % 4 // one of pHYs's type bytes
            val bytes = photo.also { it[at] = code.toByte() }
            assertEquals(malformed, planOf(bytes), "byte $code at $at")
        }
    }

    @Test
    fun `a critical chunk the scrubber does not know cannot be cleaned`() {
        assertEquals(malformed, planOf(inserted(photo, 54, pngChunk("ABCD", byteArrayOf(1, 2, 3)))))
    }

    @Test
    fun `each chunk counts against the parts limit`() {
        val limited = { parts: Int -> planOf(photo, ScrubLimits(maxParts = parts)) }
        assertEquals(Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded)), limited(3))
        assertIs<ScrubAnswer.Cleanable>(assertIs<Outcome.Ok<ScrubAnswer>>(limited(4)).value)
    }

    @Test
    fun `planning reads the chunk headers and not the picture or the colour profile`() {
        val source = ArraySource(Fixtures.bytes("png/icc.png"))
        assertIs<Outcome.Ok<ScrubAnswer>>(Scrubber.plan(source))
        val headers = setOf(8L, 33L, 54L, 2664L, 2778L)
        // Recognition reads the file's first bytes; every other read is one chunk's header.
        source.reads.drop(1).forEach { (position, size) ->
            assertTrue(position in headers && size == 8, "read of $size bytes at $position")
        }
        assertEquals(
            headers,
            source.reads
                .drop(1)
                .map { it.first }
                .toSet(),
        )
    }

    @Test
    fun `the metadata a plan reads is zeroed once planned`() {
        // Every array the source filled but the first (recognition's look at the file's start) and the chunk
        // headers: a short keyword read (text-Make), a keyword and a whole XMP packet (xmp), an eXIf (orientation-6),
        // the data after IEND (trailer).
        listOf("text-Make", "xmp", "orientation-6", "trailer").forEach { name ->
            val source = ArraySource(png("$name.png"))
            Scrubber.plan(source, ScrubLimits(), scanBuffer = 97)
            val held = source.buffersFilled.drop(1).filter { it.size != 8 }
            assertTrue(held.isNotEmpty(), name)
            assertTrue(held.all { buffer -> buffer.all { it.toInt() == 0 } }, name)
        }
    }

    @Test
    fun `a text chunk's keyword is read inside the chunk`() {
        // A short text chunk just before IEND: reading a whole keyword's worth would run past the end of the file.
        val bytes = inserted(photo, 168, pngChunk("tEXt", "Make".encodeToByteArray() + 0 + "Canon".encodeToByteArray()))
        assertEquals(setOf(ScrubCategory.CameraMakeModel), cleanablePlan(bytes).categories)
    }

    @Test
    fun `a read the source refuses is returned as the source's own error`() {
        val failure = VaultError.Io(IllegalStateException("locked"))
        val answer = Scrubber.plan(ArraySource(photo, failFrom = 54, failure = failure))
        assertEquals(Outcome.Err(failure), answer)
    }
}
