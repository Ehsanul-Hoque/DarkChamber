package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Walking a JPEG's segments to the end of its main image, and refusing one that breaks the format. Offsets in
 * these tests are from `jpeg-segments.py`'s listing of each fixture, an outside reading: `photo.jpg` is SOI, APP0
 * at 2, APP1 at 20, APP13 at 98, SOF0 at 156, four DHT, two DQT, DRI, SOS at 751 and EOI at 883 (885 bytes).
 */
class JpegStructureTest {
    private val photo: ByteArray get() = Fixtures.bytes("photo.jpg")

    private val malformed: Outcome<ScrubAnswer> = Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.Malformed))

    @Test
    fun `every JPEG fixture can be cleaned`() {
        (jpegFixtures + "photo.jpg").forEach { name ->
            assertEquals(ScrubFormat.Jpeg, cleanablePlan(Fixtures.bytes(name)).format, name)
        }
    }

    @Test
    fun `a JPEG cut before its end of image cannot be cleaned`() {
        listOf(883, 884, 800, 752, 160, 60, 21, 3).forEach { size ->
            assertEquals(malformed, planOf(photo.copyOf(size)), "cut to $size bytes")
        }
    }

    @Test
    fun `a segment claiming more bytes than the file holds cannot be cleaned`() {
        val bytes = photo.also { it[22] = 0xFF.toByte() } // APP1's length becomes 0xFF4E
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `a segment length shorter than its own length field cannot be cleaned`() {
        listOf(0, 1).forEach { length ->
            val bytes =
                photo.also {
                    it[22] = 0
                    it[23] = length.toByte()
                }
            assertEquals(malformed, planOf(bytes), "length $length")
        }
    }

    @Test
    fun `a scan header shorter than its own length field cannot be cleaned`() {
        // SOS at 751: its length at 753–754. A scan read from the wrong place could still find a marker and pass.
        listOf(0, 1).forEach { length ->
            val bytes =
                photo.also {
                    it[753] = 0
                    it[754] = length.toByte()
                }
            assertEquals(malformed, planOf(bytes), "length $length")
        }
    }

    @Test
    fun `a byte that is no marker where a segment should start cannot be cleaned`() {
        val bytes = photo.also { it[98] = 0 } // APP13's 0xFF
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `fill bytes before a marker are allowed`() {
        val filled = inserted(photo, 98, byteArrayOf(0xFF.toByte(), 0xFF.toByte()))
        cleanablePlan(filled)
    }

    @Test
    fun `an end of image before any scan cannot be cleaned`() {
        val bytes = photo.copyOfRange(0, 156) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `a scan before any frame header cannot be cleaned`() {
        // APP13 then straight to the scan: no SOF, no tables.
        val bytes = photo.copyOfRange(0, 156) + photo.copyOfRange(751, photo.size)
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `a restart marker outside a scan cannot be cleaned`() {
        val bytes = inserted(photo, 156, byteArrayOf(0xFF.toByte(), 0xD0.toByte()))
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `a marker the format reserves cannot be cleaned`() {
        listOf(0xC8, 0xF0, 0xFD, 0x02, 0xBF).forEach { code ->
            assertEquals(malformed, planOf(inserted(photo, 156, segment(code))), "marker ${code.toString(16)}")
        }
    }

    @Test
    fun `stuffed bytes and restart markers inside a scan do not end it`() {
        // stuffed.jpg holds five 0xFF 0x00 pairs and three restart markers in its scan; photo.jpg three restarts.
        assertEquals(ScrubFormat.Jpeg, cleanablePlan(jpeg("stuffed.jpg")).format)
    }

    @Test
    fun `the parts of a file are counted against the limit`() {
        // photo.jpg has twelve segments between SOI and EOI.
        assertIs<ScrubAnswer.Cleanable>((planOf(photo, ScrubLimits(maxParts = 12)) as Outcome.Ok).value)
        assertEquals(
            Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded)),
            planOf(photo, ScrubLimits(maxParts = 11)),
        )
    }

    @Test
    fun `fill bytes are counted against the limit`() {
        val filled = inserted(photo, 98, ByteArray(5) { 0xFF.toByte() })
        assertEquals(
            Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded)),
            planOf(filled, ScrubLimits(maxParts = 16)),
        )
        assertIs<ScrubAnswer.Cleanable>((planOf(filled, ScrubLimits(maxParts = 17)) as Outcome.Ok).value)
    }

    @Test
    fun `a failed read is returned as the source's own error`() {
        val failure = VaultError.Io(IllegalStateException("locked"))
        // From the start, at a segment header, and at the first read of the image data (the scan starts at 765).
        listOf(0L, 30L, 500L, 765L).forEach { from ->
            assertEquals(
                Outcome.Err(failure),
                Scrubber.plan(ArraySource(photo, failFrom = from, failure = failure), ScrubLimits()),
                "failing from $from",
            )
        }
    }

    @Test
    fun `the file's image data and metadata are zeroed once planned`() {
        // Every array the source filled with more than a header's or signature's worth of bytes: the image data
        // scanned (97 bytes at a time), the metadata segments read whole, the data after the image.
        listOf(photo, jpeg("exif-all.jpg"), jpeg("iptc.jpg"), jpeg("trailer.jpg")).forEach { file ->
            val source = ArraySource(file)
            Scrubber.plan(source, ScrubLimits(), scanBuffer = 97)
            val held = source.buffersFilled.filter { it.size > 16 }
            assertTrue(held.isNotEmpty())
            assertTrue(held.all { buffer -> buffer.all { it.toInt() == 0 } })
        }
    }

    @Test
    fun `reading the image data in small pieces plans the same as in one`() {
        (jpegFixtures + "photo.jpg").forEach { name ->
            val whole = cleanablePlan(Fixtures.bytes(name)).described()
            (2..7).forEach { size ->
                assertEquals(
                    whole,
                    cleanablePlan(Fixtures.bytes(name), scanBuffer = size).described(),
                    "$name by $size",
                )
            }
        }
    }
}
