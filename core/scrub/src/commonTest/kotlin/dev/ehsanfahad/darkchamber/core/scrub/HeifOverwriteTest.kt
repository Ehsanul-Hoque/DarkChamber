package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.CameraMakeModel
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.DateTaken
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Location
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Other
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.OwnerSerial
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Software
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * What a HEIF image's metadata items are overwritten with, and what they are reported to hold. exiftool's
 * `-Orientation#=N` writes an Exif item of exactly the orientation-only block the scrubber writes (48 bytes: the
 * TIFF header's offset 6, `Exif` and two NULs, the TIFF), so `orientation-N.heic` is the expected answer, made by a
 * tool. Item ranges are from `t007-helper.py listing`: in every `exif-` file the Exif item starts at 502.
 */
class HeifOverwriteTest {
    private val gps: ByteArray get() = heic("exif-gps.heic")

    /** The Exif item of [bytes] from 502, [size] bytes long, after cleaning. */
    private fun cleanedExif(
        bytes: ByteArray,
        size: Int,
    ): ByteArray = cleaned(bytes).copyOfRange(502, 502 + size)

    /** An Exif item holding no tag: offset 6, `Exif` and two NULs, a big-endian TIFF header and an empty IFD. */
    private val emptyExif: ByteArray =
        byteArrayOf(0, 0, 0, 6) + "Exif".encodeToByteArray() + byteArrayOf(0, 0) +
            byteArrayOf(0x4D, 0x4D, 0, 0x2A, 0, 0, 0, 8, 0, 0, 0, 0, 0, 0)

    @Test
    fun `an orientation alone is kept as exiftool writes it`() {
        listOf("orientation-3.heic", "orientation-6.heic").forEach { name ->
            assertContentEquals(heic(name), cleaned(heic(name)), name)
        }
    }

    @Test
    fun `an Exif item that turns the picture keeps only the turn`() {
        // exif-all: a 338-byte Exif item with orientation 6.
        val item = cleanedExif(heic("exif-all.heic"), 338)
        assertContentEquals(heic("orientation-6.heic").copyOfRange(502, 550), item.copyOfRange(0, 48))
        assertTrue(item.copyOfRange(48, 338).all { it.toInt() == 0 })
    }

    @Test
    fun `an Exif item that does not turn the picture is emptied`() {
        val item = cleanedExif(gps, 182)
        assertContentEquals(emptyExif, item.copyOfRange(0, 24))
        assertTrue(item.copyOfRange(24, 182).all { it.toInt() == 0 })
    }

    @Test
    fun `an Exif item too small for its turn is emptied`() {
        // orientation-6 with its IFD cut to the orientation entry and the item to 40 bytes: still turned, no room.
        val bytes = heic("orientation-6.heic").also { it[521] = 1 }
        bytes[bytes.boxAt("iloc") + 43] = 40
        val item = cleanedExif(bytes, 40)
        assertContentEquals(emptyExif, item.copyOfRange(0, 24))
        assertTrue(item.copyOfRange(24, 40).all { it.toInt() == 0 })
    }

    @Test
    fun `an Exif item too small for any block is zeroed`() {
        val bytes = gps.also { it[it.boxAt("iloc") + 43] = 23 }
        assertTrue(cleanedExif(bytes, 23).all { it.toInt() == 0 })
        val fits = gps.also { it[it.boxAt("iloc") + 43] = 24 }
        assertContentEquals(emptyExif, cleanedExif(fits, 24))
    }

    @Test
    fun `an Exif item too small for its header offset is other details and zeroed`() {
        val bytes = gps.also { it[it.boxAt("iloc") + 43] = 3 }
        assertEquals(setOf(Other), cleanablePlan(bytes).categories)
        assertTrue(cleanedExif(bytes, 3).all { it.toInt() == 0 })
    }

    @Test
    fun `an item in two extents or in idat gets the same bytes`() {
        val expected = cleanedExif(gps, 182)
        assertContentEquals(expected, cleaned(heic("iloc-extents.heic")).copyOfRange(510, 692))
        assertContentEquals(expected, cleaned(heic("iloc-idat.heic")).copyOfRange(498, 680))
        assertContentEquals(expected, cleaned(heic("iloc-wide.heic")).copyOfRange(536, 718))
    }

    @Test
    fun `an XMP item becomes an empty packet padded with spaces`() {
        // xmp.heic: the XMP item is 522–3863.
        val item = cleaned(heic("xmp.heic")).copyOfRange(522, 3863).decodeToString()
        val head = "<?xpacket begin=\"\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?><x:xmpmeta xmlns:x=\"adobe:ns:meta/\"/>"
        val tail = "<?xpacket end=\"w\"?>"
        assertEquals(head + " ".repeat(3341 - head.length - tail.length) + tail, item)
    }

    @Test
    fun `an XMP item too small for a packet becomes spaces`() {
        // xmp.heic's iloc: version 0, the XMP entry second, its length's low byte at +43.
        val bytes = heic("xmp.heic")
        val iloc = bytes.boxAt("iloc")
        bytes[iloc + 40] = 0
        bytes[iloc + 41] = 0
        bytes[iloc + 42] = 0
        bytes[iloc + 43] = 105
        assertEquals(" ".repeat(105), cleaned(bytes).copyOfRange(522, 627).decodeToString())
        bytes[iloc + 43] = 106
        assertTrue(cleaned(bytes).copyOfRange(522, 628).decodeToString().startsWith("<?xpacket begin"))
    }

    @Test
    fun `everything outside the metadata items is unchanged`() {
        (heicFixtures + "photo.heic").forEach { name ->
            val bytes = Fixtures.bytes(name)
            val out = cleaned(bytes)
            val inside = cleanablePlan(bytes).edits.map { it.start until it.end }
            bytes.indices.filter { i -> inside.none { i.toLong() in it } }.forEach { i ->
                assertEquals(bytes[i], out[i], "$name at $i")
            }
        }
    }

    @Test
    fun `each item is reported as its kinds of detail`() {
        mapOf(
            "exif-gps" to setOf(Location),
            "exif-camera" to setOf(CameraMakeModel),
            "exif-date" to setOf(DateTaken),
            "exif-software" to setOf(Software),
            "exif-owner" to setOf(OwnerSerial),
            "exif-settings" to setOf(Other),
            "orientation-6" to emptySet(),
            "exif-all" to setOf(Location, CameraMakeModel, DateTaken, Software, OwnerSerial),
            "xmp" to setOf(Location, CameraMakeModel, DateTaken, Software, OwnerSerial, Other),
            "exif-xmp" to setOf(Location, CameraMakeModel, Other),
            "rotated" to setOf(Location),
            "iloc-idat" to setOf(Location),
            "iloc-extents" to setOf(Location),
        ).forEach { (name, categories) -> assertEquals(categories, cleanablePlan(heic("$name.heic")).categories, name) }
    }

    @Test
    fun `an Exif item whose TIFF offset points outside it is other details`() {
        // 0x7F000006, 0x80000006 and 0xFFFFFFFA: the last two are past what a 32-bit signed position can say, and
        // the last would put the TIFF header 2 bytes before the item's start.
        listOf(byteArrayOf(0x7F, 0, 0, 6), byteArrayOf(-0x80, 0, 0, 6), byteArrayOf(-1, -1, -1, -6)).forEach { offset ->
            val bytes = gps.also { offset.copyInto(it, 502) }
            assertEquals(setOf(Other), cleanablePlan(bytes).categories, "offset ${offset.toList()}")
            assertContentEquals(emptyExif, cleanedExif(bytes, 24))
        }
    }

    @Test
    fun `metadata larger than a plan reads cannot be cleaned`() {
        // Its replacement is as large as it is, so the limit bounds memory too. exif-gps: one 182-byte item;
        // exif-xmp: 114 and 2785 bytes, 2899 together.
        val limited = Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded))
        assertEquals(limited, planOf(gps, ScrubLimits(maxRead = 181)))
        assertIs<ScrubAnswer.Cleanable>(
            assertIs<Outcome.Ok<ScrubAnswer>>(planOf(gps, ScrubLimits(maxRead = 182))).value,
        )
        val both = heic("exif-xmp.heic")
        assertEquals(limited, planOf(both, ScrubLimits(maxRead = 2898)))
        assertIs<ScrubAnswer.Cleanable>(
            assertIs<Outcome.Ok<ScrubAnswer>>(planOf(both, ScrubLimits(maxRead = 2899))).value,
        )
    }

    @Test
    fun `an item's data is zeroed once read`() {
        mapOf("exif-gps" to 182, "xmp" to 3341, "iloc-extents" to 182).forEach { (name, size) ->
            val source = ArraySource(heic("$name.heic"))
            Scrubber.plan(source)
            val held = source.buffersFilled.filter { it.size == size }
            assertTrue(held.isNotEmpty(), name)
            assertTrue(held.all { buffer -> buffer.all { it.toInt() == 0 } }, name)
        }
    }

    @Test
    fun `a read the source refuses is returned as the source's own error`() {
        val failure = VaultError.Io(IllegalStateException("locked"))
        assertEquals(Outcome.Err(failure), Scrubber.plan(ArraySource(gps, failFrom = 502, failure = failure)))
    }
}
