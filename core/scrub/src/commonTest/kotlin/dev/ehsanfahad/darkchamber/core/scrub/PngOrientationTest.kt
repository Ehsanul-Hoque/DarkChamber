package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.CameraMakeModel
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.DateTaken
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Location
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Other
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.OwnerSerial
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Software
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/**
 * A PNG's `eXIf` chunk is cut to the orientation alone. exiftool writing `-Orientation#=N` on `photo.png` produces
 * exactly that chunk — Orientation and YCbCrPositioning 1, big-endian, its CRC — so `orientation-N.png` is the
 * expected answer, written by a tool: a cleaned file must equal it byte for byte. In every `orientation-` file the
 * eXIf runs from 54 to 104 (`png-chunks.py`).
 */
class PngOrientationTest {
    private val photo: ByteArray get() = Fixtures.bytes("photo.png")

    @Test
    fun `an orientation alone is kept as exiftool writes it`() {
        listOf(3, 6, 8).forEach { n ->
            val bytes = png("orientation-$n.png")
            assertContentEquals(bytes, cleaned(bytes), "orientation $n")
        }
    }

    @Test
    fun `everything but the orientation is cut from the eXIf`() {
        listOf("exif-all", "orientation-6-intel").forEach { name ->
            assertContentEquals(png("orientation-6.png"), cleaned(png("$name.png")), name)
        }
    }

    @Test
    fun `an eXIf starting with a JPEG's Exif identifier is damaged as the platforms read it`() {
        // exiftool reads orientation 6 from it; ImageIO shows the file unturned, and so does the cleaned file.
        val bytes = png("exif-prefixed.png")
        assertContentEquals(photo, cleaned(bytes))
        assertEquals(setOf(Other), cleanablePlan(bytes).categories)
    }

    @Test
    fun `an eXIf with no turn is dropped`() {
        listOf("orientation-1", "exif-gps", "sips").forEach { name ->
            val kept = cleaned(png("$name.png"))
            assertEquals(-1, kept.indexOfChunk("eXIf"), name)
        }
        assertContentEquals(photo, cleaned(png("orientation-1.png")))
    }

    @Test
    fun `the first eXIf decides and a second is dropped`() {
        val six = png("orientation-6.png")
        val eight = png("orientation-8.png").copyOfRange(54, 104)
        assertContentEquals(six, cleaned(inserted(six, 104, eight)))
    }

    @Test
    fun `a damaged eXIf is dropped as other details`() {
        val bytes = inserted(photo, 54, pngChunk("eXIf", "not a TIFF".encodeToByteArray()))
        assertContentEquals(photo, cleaned(bytes))
        assertEquals(setOf(Other), cleanablePlan(bytes).categories)
    }

    @Test
    fun `an eXIf larger than a plan reads cannot be cleaned`() {
        val six = png("orientation-6.png") // its eXIf holds 38 bytes
        assertEquals(
            Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded)),
            planOf(six, ScrubLimits(maxRead = 37)),
        )
        val plan = (planOf(six, ScrubLimits(maxRead = 38)) as Outcome.Ok).value
        assertEquals(ScrubAnswer.Cleanable::class, plan::class)
    }

    @Test
    fun `the eXIf's details are reported`() {
        assertEquals(setOf(Location), cleanablePlan(png("exif-gps.png")).categories)
        assertEquals(
            setOf(Location, CameraMakeModel, DateTaken, Software, OwnerSerial),
            cleanablePlan(png("exif-all.png")).categories,
        )
        assertEquals(emptySet(), cleanablePlan(png("orientation-6.png")).categories)
        // sips: an eXIf of storage tags only, and an XMP packet.
        assertEquals(setOf(Other), cleanablePlan(png("sips.png")).categories)
    }

    /** Where a chunk of [type] starts, or -1. */
    private fun ByteArray.indexOfChunk(type: String): Int {
        var at = 8
        while (at + 8 <= size) {
            val length = (0 until 4).fold(0) { acc, i -> (acc shl 8) or (this[at + i].toInt() and 0xFF) }
            if (copyOfRange(at + 4, at + 8).decodeToString() == type) return at
            at += 12 + length
        }
        return -1
    }
}
