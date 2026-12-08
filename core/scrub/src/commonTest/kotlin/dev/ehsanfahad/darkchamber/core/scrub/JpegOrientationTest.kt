package dev.ehsanfahad.darkchamber.core.scrub

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * A photo turned by its Exif orientation keeps that turn: its Exif goes, and a new one holding the orientation
 * alone takes its place. The new segment's contents are checked from outside — `exiftool -validate` and the
 * platform decoders read the cleaned files (the iOS decode test and the recorded listings) — so these tests pin
 * where it goes and that the rest of the file is exactly what the cuts in [JpegKeepDropTest] leave.
 */
class JpegOrientationTest {
    /** The segment the cleaned file gained at [at], checked to be an APP1 Exif whose length field is its own. */
    private fun addedSegment(
        cleaned: ByteArray,
        at: Int,
        rest: Int,
    ): ByteArray {
        val added = cleaned.copyOfRange(at, cleaned.size - rest)
        assertEquals(listOf(0xFF, 0xE1), added.take(2).map { it.toInt() and 0xFF }, "an APP1 marker")
        assertEquals(added.size - 2, ((added[2].toInt() and 0xFF) shl 8) or (added[3].toInt() and 0xFF), "its length")
        assertContentEquals("Exif".encodeToByteArray() + 0 + 0, added.copyOfRange(4, 10), "the Exif identifier")
        return added
    }

    /** Cleans [name], whose JFIF ends at 20, and returns the Exif segment added after it. */
    private fun cleanedWithOrientation(
        name: String,
        vararg cuts: Pair<Int, Int>,
    ): ByteArray {
        val file = jpeg(name)
        val expectedWithout = without(file, *cuts)
        val out = cleaned(file)
        assertContentEquals(file.copyOfRange(0, 20), out.copyOfRange(0, 20), "SOI and JFIF first")
        val rest = expectedWithout.size - 20
        assertContentEquals(
            expectedWithout.copyOfRange(20, expectedWithout.size),
            out.copyOfRange(out.size - rest, out.size),
        )
        return addedSegment(out, 20, rest)
    }

    @Test
    fun `a turned photo gains an orientation Exif after its JFIF header`() {
        cleanedWithOrientation("orientation-6.jpg", 20 to 110, 110 to 168)
    }

    @Test
    fun `each orientation writes its own value`() {
        val three = cleanedWithOrientation("orientation-3.jpg", 20 to 110, 110 to 168)
        val six = cleanedWithOrientation("orientation-6.jpg", 20 to 110, 110 to 168)
        val eight = cleanedWithOrientation("orientation-8.jpg", 20 to 110, 110 to 168)
        assertNotEquals(three.toList(), six.toList())
        assertNotEquals(six.toList(), eight.toList())
        assertNotEquals(three.toList(), eight.toList())
    }

    @Test
    fun `a little-endian Exif's orientation is read the same`() {
        val intel = cleanedWithOrientation("orientation-6-intel.jpg", 20 to 120, 120 to 178)
        val motorola = cleanedWithOrientation("orientation-6.jpg", 20 to 110, 110 to 168)
        assertContentEquals(motorola, intel)
    }

    @Test
    fun `a photo with every kind of detail keeps only its orientation`() {
        val all = cleanedWithOrientation("exif-all.jpg", 20 to 394, 394 to 452)
        assertContentEquals(cleanedWithOrientation("orientation-6.jpg", 20 to 110, 110 to 168), all)
    }

    @Test
    fun `without a JFIF header the orientation Exif follows SOI`() {
        val file = without(jpeg("orientation-6.jpg"), 2 to 20)
        val out = cleaned(file)
        val rest = without(file, 2 to 92, 92 to 150).size - 2
        addedSegment(out, 2, rest)
    }

    @Test
    fun `cleaning a cleaned file changes nothing`() {
        (jpegFixtures + "photo.jpg").forEach { name ->
            val once = cleaned(Fixtures.bytes(name))
            assertContentEquals(once, cleaned(once), name)
        }
    }
}
