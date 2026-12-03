package dev.ehsanfahad.darkchamber.core.scrub

import kotlin.test.Test
import kotlin.test.assertContentEquals

/**
 * What a cleaned JPEG keeps and loses, byte for byte. Each expected file is the fixture with whole segments cut out
 * at the offsets `jpeg-segments.py` lists for it — an outside reading — so these pin the keep and drop lists
 * without restating the scrubber's own parsing. (Files whose orientation is not 1 gain an Exif segment and are
 * tested on their own.)
 */
class JpegKeepDropTest {
    private val photo: ByteArray get() = Fixtures.bytes("photo.jpg")

    private fun assertCleanedTo(
        expected: ByteArray,
        file: ByteArray,
    ) = assertContentEquals(expected, cleaned(file))

    @Test
    fun `Exif and Photoshop segments go and the image segments stay`() {
        // sips writes APP1 Exif at 20 and APP13 at 98; JFIF, the tables, the frame, the scan and EOI stay.
        assertCleanedTo(without(photo, 20 to 98, 98 to 156), photo)
    }

    @Test
    fun `a comment goes`() {
        val file = jpeg("comment.jpg")
        assertCleanedTo(without(file, 20 to 98, 98 to 156, 156 to 179), file)
    }

    @Test
    fun `both parts of an ICC profile stay`() {
        val file = jpeg("icc-two-part.jpg")
        assertCleanedTo(without(file, 20 to 98, 98 to 156), file)
    }

    @Test
    fun `Adobe's colour transform segment stays`() {
        val file = jpeg("cmyk.jpg")
        assertCleanedTo(without(file, 20 to 86), file)
    }

    @Test
    fun `an MPF index and the images after the end of the main image go`() {
        val file = jpeg("mpf.jpg")
        assertCleanedTo(without(file, 20 to 110, 110 to 188, 188 to 246, 975 to 1721), file)
    }

    @Test
    fun `data after the end of the image goes when nothing declares it`() {
        val file = jpeg("trailer.jpg")
        assertCleanedTo(without(file, 20 to 98, 98 to 156, 885 to 1631), file)
    }

    @Test
    fun `XMP and every extended XMP part go`() {
        val file = jpeg("xmp-extended.jpg")
        assertCleanedTo(without(file, 20 to 98, 98 to 156, 156 to 3030, 3030 to 68567, 68567 to 83555), file)
    }

    @Test
    fun `IPTC goes`() {
        val file = jpeg("iptc.jpg")
        assertCleanedTo(without(file, 20 to 98, 98 to 240), file)
    }

    @Test
    fun `an Exif thumbnail goes with its Exif`() {
        val file = jpeg("exif-thumbnail.jpg")
        assertCleanedTo(without(file, 20 to 938, 938 to 996), file)
    }

    @Test
    fun `a JFIF header carrying a thumbnail goes whole`() {
        val file = jpeg("jfif-thumbnail.jpg")
        assertCleanedTo(without(file, 2 to 26, 26 to 104, 104 to 162), file)
    }

    @Test
    fun `an Exif whose orientation is 1 goes without a replacement`() {
        val file = jpeg("orientation-1.jpg")
        assertCleanedTo(without(file, 20 to 128, 128 to 186), file)
    }

    @Test
    fun `a progressive file keeps the tables between its scans`() {
        val file = jpeg("progressive.jpg")
        assertCleanedTo(without(file, 20 to 176, 176 to 234), file)
    }

    @Test
    fun `a file whose image data holds stuffed bytes keeps all of it`() {
        val file = jpeg("stuffed.jpg")
        assertCleanedTo(without(file, 20 to 98, 98 to 156), file)
    }

    @Test
    fun `a metadata segment between scans goes`() {
        // progressive.jpg: a DHT at 495 follows the first scan.
        val file = inserted(jpeg("progressive.jpg"), 495, segment(0xFE, "between scans".encodeToByteArray()))
        assertCleanedTo(cleaned(jpeg("progressive.jpg")), file)
    }

    @Test
    fun `a second JFIF header later in the file goes`() {
        val file = inserted(photo, 156, photo.copyOfRange(2, 20))
        assertCleanedTo(cleaned(photo), file)
    }

    /** photo.jpg with its JFIF header (2 to 20) replaced by an APP0 holding [payload]. */
    private fun withApp0(payload: ByteArray): ByteArray =
        without(photo, 2 to 20).let { inserted(it, 2, segment(0xE0, payload)) }

    /** photo.jpg's JFIF fields: identifier, version, units, densities, thumbnail width 0 and height 0. */
    private val jfifFields: ByteArray get() = photo.copyOfRange(6, 20)

    @Test
    fun `a JFIF header is kept only when it is exactly its fields with no thumbnail`() {
        val withoutJfif = without(cleaned(photo), 2 to 20)
        mapOf(
            "extra bytes" to jfifFields + byteArrayOf(0, 0, 0),
            "a thumbnail width" to jfifFields.copyOf().also { it[12] = 1 },
            "a thumbnail height" to jfifFields.copyOf().also { it[13] = 1 },
            "another identifier" to "JFXX".encodeToByteArray() + ByteArray(10),
        ).forEach { (case, payload) -> assertContentEquals(withoutJfif, cleaned(withApp0(payload)), case) }
        assertContentEquals(cleaned(photo), cleaned(withApp0(jfifFields)), "plain JFIF")
    }

    @Test
    fun `only the first Exif decides the orientation`() {
        // orientation-6.jpg with orientation-3.jpg's Exif (20 to 110) placed after its own, before SOF at 168.
        val two = inserted(jpeg("orientation-6.jpg"), 168, jpeg("orientation-3.jpg").copyOfRange(20, 110))
        assertContentEquals(cleaned(jpeg("orientation-6.jpg")), cleaned(two))
    }

    @Test
    fun `an orientation out of range or of the wrong shape adds no Exif`() {
        // exiftool -v3 lists orientation-6.jpg's Orientation entry at 40: tag 0x0112, type at 42, count at 44.
        val file = jpeg("orientation-6.jpg")
        assertContentEquals(byteArrayOf(0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6), file.copyOfRange(40, 50))
        val plain = without(file, 20 to 110, 110 to 168)
        assertContentEquals(plain, cleaned(file.copyOf().also { it[43] = 4 }), "type LONG")
        assertContentEquals(plain, cleaned(file.copyOf().also { it[47] = 2 }), "count 2")
        listOf("orientation-0.jpg", "orientation-9.jpg").forEach { name ->
            assertContentEquals(without(jpeg(name), 20 to 110, 110 to 168), cleaned(jpeg(name)), name)
        }
    }

    @Test
    fun `the rarer segments a decoder needs stay`() {
        // DAC, DNL, DHP and EXP (arithmetic coding, line count, hierarchical files): no tool here writes them, so
        // each is placed before the frame header — where APP13 ended — and must stay there, after JFIF.
        listOf(0xCC, 0xDC, 0xDE, 0xDF).forEach { code ->
            val table = segment(code, byteArrayOf(1, 2))
            assertContentEquals(inserted(cleaned(photo), 20, table), cleaned(inserted(photo, 156, table)), "$code")
        }
    }

    @Test
    fun `segments the keep list does not name go`() {
        val others =
            listOf(
                segment(0xE5, "anything".encodeToByteArray()),
                segment(0xE2, "FPXR".encodeToByteArray() + 0),
                segment(0xEE, "NotAdobe".encodeToByteArray()),
                segment(0xE1, "Vendor".encodeToByteArray() + 0),
                segment(0xE0, "JFXX".encodeToByteArray() + 0),
                segment(0xEF, ByteArray(0)),
            )
        others.forEachIndexed { i, other ->
            assertContentEquals(cleaned(photo), cleaned(inserted(photo, 156, other)), "segment $i")
        }
    }
}
