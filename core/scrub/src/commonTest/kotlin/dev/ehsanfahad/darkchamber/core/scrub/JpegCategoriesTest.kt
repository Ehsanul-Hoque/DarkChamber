package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.CameraMakeModel
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.DateTaken
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.ExtraImages
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Location
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Other
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.OwnerSerial
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Software
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The kinds of detail a JPEG's plan reports finding. Each `jpeg/tags/` fixture is the base photo with one tag
 * written by exiftool (whose base Exif holds only how the picture is stored — nothing reported), so each mapping
 * is pinned on its own.
 */
class JpegCategoriesTest {
    private val photo: ByteArray get() = Fixtures.bytes("photo.jpg")

    private fun categoriesOf(bytes: ByteArray): Set<ScrubCategory> = cleanablePlan(bytes).categories

    private fun tagged(name: String): Set<ScrubCategory> = categoriesOf(Fixtures.bytes("jpeg/tags/$name.jpg"))

    @Test
    fun `each Exif tag is reported as its kind of detail`() {
        mapOf(
            "Make" to CameraMakeModel,
            "Model" to CameraMakeModel,
            "LensMake" to CameraMakeModel,
            "LensModel" to CameraMakeModel,
            "Software" to Software,
            "HostComputer" to Software,
            "ModifyDate" to DateTaken,
            "DateTimeOriginal" to DateTaken,
            "CreateDate" to DateTaken,
            "OffsetTime" to DateTaken,
            "OffsetTimeOriginal" to DateTaken,
            "OffsetTimeDigitized" to DateTaken,
            "SubSecTime" to DateTaken,
            "SubSecTimeOriginal" to DateTaken,
            "SubSecTimeDigitized" to DateTaken,
            "Artist" to OwnerSerial,
            "Copyright" to OwnerSerial,
            "XPAuthor" to OwnerSerial,
            "OwnerName" to OwnerSerial,
            "SerialNumber" to OwnerSerial,
            "LensSerialNumber" to OwnerSerial,
            "ImageUniqueID" to OwnerSerial,
            "GPSLatitude" to Location,
            "ImageDescription" to Other,
            "UserComment" to Other,
        ).forEach { (tag, category) -> assertEquals(setOf(category), tagged("exif-$tag"), tag) }
    }

    @Test
    fun `a GPS block holding only its version is no location`() {
        assertEquals(emptySet(), tagged("exif-GPSVersionID"))
    }

    @Test
    fun `each IPTC field is reported as its kind of detail`() {
        mapOf(
            "City" to Location,
            "Sub-location" to Location,
            "Province-State" to Location,
            "Country-PrimaryLocationCode" to Location,
            "Country-PrimaryLocationName" to Location,
            "DateCreated" to DateTaken,
            "TimeCreated" to DateTaken,
            "DigitalCreationDate" to DateTaken,
            "DigitalCreationTime" to DateTaken,
            "OriginatingProgram" to Software,
            "ProgramVersion" to Software,
            "By-line" to OwnerSerial,
            "CopyrightNotice" to OwnerSerial,
            "Caption-Abstract" to Other,
        ).forEach { (field, category) -> assertEquals(setOf(category), tagged("iptc-$field"), field) }
    }

    @Test
    fun `each XMP property is reported as its kind of detail beside other details`() {
        // XMP is open-ended and only searched for known names, so it always counts as other details too.
        mapOf(
            "GPSLatitude" to Location,
            "GPSLongitude" to Location,
            "City" to Location,
            "State" to Location,
            "Country" to Location,
            "Location" to Location,
            "Make" to CameraMakeModel,
            "Model" to CameraMakeModel,
            "Lens" to CameraMakeModel,
            "LensModel" to CameraMakeModel,
            "DateTimeOriginal" to DateTaken,
            "CreateDate" to DateTaken,
            "DateCreated" to DateTaken,
            "CreatorTool" to Software,
            "SerialNumber" to OwnerSerial,
            "BodySerialNumber" to OwnerSerial,
            "OwnerName" to OwnerSerial,
            "Creator" to OwnerSerial,
            "Rights" to OwnerSerial,
        ).forEach { (property, category) -> assertEquals(setOf(category, Other), tagged("xmp-$property"), property) }
        assertEquals(setOf(Other), tagged("xmp-Description"))
    }

    @Test
    fun `an XMP property written as an attribute is found too`() {
        val packet =
            "http://ns.adobe.com/xap/1.0/".encodeToByteArray() + 0 +
                "<rdf:Description exif:GPSLatitude='51,30N' tiff:Make=\"Canon\"/>".encodeToByteArray()
        assertEquals(setOf(Location, CameraMakeModel, Other), categoriesOf(inserted(photo, 156, segment(0xE1, packet))))
    }

    @Test
    fun `a name inside a longer name is not that property`() {
        val packet =
            "http://ns.adobe.com/xap/1.0/".encodeToByteArray() + 0 +
                "<x:CityHall>1</x:CityHall><x:MakeUp>2</x:MakeUp>".encodeToByteArray()
        assertEquals(setOf(Other), categoriesOf(inserted(photo, 156, segment(0xE1, packet))))
    }

    @Test
    fun `files with several kinds report each`() {
        assertEquals(
            setOf(Location, CameraMakeModel, DateTaken, Software, OwnerSerial),
            categoriesOf(jpeg("exif-all.jpg")),
        )
        assertEquals(
            setOf(Location, CameraMakeModel, DateTaken, Software, OwnerSerial, Other),
            categoriesOf(jpeg("xmp.jpg")),
        )
        assertEquals(setOf(Location, DateTaken, Software, OwnerSerial, Other), categoriesOf(jpeg("iptc.jpg")))
    }

    @Test
    fun `nothing is reported for a file holding only how its picture is stored`() {
        // exif-storage.jpg holds every storage-only tag exiftool writes, in the main IFD, the Exif IFD and interop.
        listOf(
            "photo.jpg",
            "jpeg/exif-storage.jpg",
            "jpeg/orientation-6.jpg",
            "jpeg/icc-two-part.jpg",
            "jpeg/cmyk.jpg",
            "jpeg/stuffed.jpg",
        ).forEach { assertEquals(emptySet(), categoriesOf(Fixtures.bytes(it)), it) }
    }

    @Test
    fun `thumbnails and secondary and trailing images are extra images`() {
        listOf("exif-thumbnail.jpg", "jfif-thumbnail.jpg", "mpf.jpg", "trailer.jpg")
            .forEach { assertEquals(setOf(ExtraImages), categoriesOf(jpeg(it)), it) }
    }

    @Test
    fun `trailing data is extra images only when it holds an image or a video`() {
        val video = byteArrayOf(0, 0, 0, 0x18) + "ftypmp42".encodeToByteArray() + ByteArray(12)
        assertEquals(setOf(ExtraImages), categoriesOf(photo + video))
        assertEquals(setOf(Other), categoriesOf(photo + "vendor notes".encodeToByteArray()))
        assertEquals(emptySet(), categoriesOf(photo + ByteArray(4096)))
    }

    @Test
    fun `a comment and the other segments dropped unread are other details`() {
        assertEquals(setOf(Other), categoriesOf(jpeg("comment.jpg")))
        assertEquals(setOf(Other), categoriesOf(jpeg("exif-settings.jpg")))
        assertEquals(setOf(Other), categoriesOf(jpeg("xmp-extended.jpg")))
        listOf(
            segment(0xE5, "anything".encodeToByteArray()),
            segment(0xE2, "FPXR".encodeToByteArray() + 0),
            segment(0xEE, "NotAdobe".encodeToByteArray()),
            segment(0xE1, "Vendor".encodeToByteArray() + 0),
            segment(0xE0, "JFXX".encodeToByteArray() + 0),
            segment(0xED, "Not Photoshop".encodeToByteArray()),
        ).forEachIndexed { i, other ->
            assertEquals(setOf(Other), categoriesOf(inserted(photo, 156, other)), "segment $i")
        }
    }

    @Test
    fun `an empty segment and a second plain JFIF header report nothing`() {
        assertEquals(emptySet(), categoriesOf(inserted(photo, 156, segment(0xFE))))
        assertEquals(emptySet(), categoriesOf(inserted(photo, 156, segment(0xE7))))
        assertEquals(emptySet(), categoriesOf(inserted(photo, 156, photo.copyOfRange(2, 20))))
    }

    @Test
    fun `an Exif block that cannot be read is other details`() {
        val exif = "Exif".encodeToByteArray() + 0 + 0
        listOf("XX garbage", "M", "", "MM").forEach { tiff ->
            val damaged = segment(0xE1, exif + tiff.encodeToByteArray())
            assertEquals(setOf(Other), categoriesOf(inserted(photo, 156, damaged)), "TIFF '$tiff'")
        }
    }

    /** photo.jpg with its JFIF header (2 to 20) replaced by an APP0 holding [payload]. */
    private fun withApp0(payload: ByteArray): ByteArray = inserted(without(photo, 2 to 20), 2, segment(0xE0, payload))

    @Test
    fun `a dropped JFIF header is extra images when it can carry a thumbnail`() {
        val fields = photo.copyOfRange(6, 20)
        mapOf(
            "extra bytes" to (fields + byteArrayOf(0, 0, 0) to setOf(ExtraImages)),
            "a thumbnail width" to (fields.copyOf().also { it[12] = 1 } to setOf(ExtraImages)),
            "a thumbnail height" to (fields.copyOf().also { it[13] = 1 } to setOf(ExtraImages)),
            "another identifier" to ("JFXX".encodeToByteArray() + ByteArray(10) to setOf(Other)),
            "too short for its fields" to (fields.copyOf(9) to setOf(Other)),
        ).forEach { (case, expected) -> assertEquals(expected.second, categoriesOf(withApp0(expected.first)), case) }
    }

    @Test
    fun `a tag in the thumbnail's own IFD is reported too`() {
        assertEquals(setOf(ExtraImages, Software), categoriesOf(jpeg("exif-thumbnail-software.jpg")))
    }

    @Test
    fun `an Exif block with the wrong magic number is other details`() {
        val tiff = "MM".encodeToByteArray() + byteArrayOf(0, 0x2B, 0, 0, 0, 8, 0, 0, 0, 0, 0, 0)
        val exif = segment(0xE1, "Exif".encodeToByteArray() + 0 + 0 + tiff)
        assertEquals(setOf(Other), categoriesOf(inserted(photo, 156, exif)))
    }

    @Test
    fun `an extended XMP part is searched like the main packet`() {
        val part =
            "http://ns.adobe.com/xmp/extension/".encodeToByteArray() + 0 + ByteArray(40) +
                "<exif:GPSLatitude>51,30N</exif:GPSLatitude>".encodeToByteArray()
        assertEquals(setOf(Location, Other), categoriesOf(inserted(photo, 156, segment(0xE1, part))))
    }

    @Test
    fun `a near miss before a property does not hide it`() {
        val packet =
            "http://ns.adobe.com/xap/1.0/".encodeToByteArray() + 0 +
                "<x:CityHall/><photoshop:City>London</photoshop:City>".encodeToByteArray()
        assertEquals(setOf(Location, Other), categoriesOf(inserted(photo, 156, segment(0xE1, packet))))
    }

    @Test
    fun `an IPTC envelope field reports nothing`() {
        assertEquals(emptySet(), tagged("iptc-CodedCharacterSet"))
    }

    @Test
    fun `trailing images are found wherever the pieces they are read in split them`() {
        val video = byteArrayOf(0, 0, 0, 0x18) + "ftypmp42".encodeToByteArray()
        val jpegStart = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        for (scanBuffer in 4..9) {
            for (pad in 0..5) {
                listOf(video, jpegStart).forEach { image ->
                    val file = photo + ByteArray(pad) { 1 } + image
                    assertEquals(
                        setOf(ExtraImages),
                        cleanablePlan(file, scanBuffer).categories,
                        "by $scanBuffer after $pad",
                    )
                }
            }
        }
    }

    /** An image-resource block: `8BIM` (or [signature]), [id], an empty name, [data]'s size, [data], padded even. */
    private fun resource(
        id: Int,
        data: ByteArray,
        signature: String = "8BIM",
        size: Int = data.size,
    ): ByteArray {
        val header =
            signature.encodeToByteArray() +
                byteArrayOf((id shr 8).toByte(), id.toByte(), 0, 0) +
                byteArrayOf((size shr 24).toByte(), (size shr 16).toByte(), (size shr 8).toByte(), size.toByte())
        return header + data + ByteArray(data.size % 2)
    }

    private fun photoshop(vararg parts: ByteArray): ByteArray =
        segment(0xED, parts.fold("Photoshop 3.0".encodeToByteArray() + 0) { acc, part -> acc + part })

    private fun iptc(vararg bytes: Int): ByteArray = resource(0x0404, ByteArray(bytes.size) { bytes[it].toByte() })

    @Test
    fun `a Photoshop or IPTC block that breaks its format is other details`() {
        mapOf(
            "cut inside a resource signature" to photoshop("8B".encodeToByteArray()),
            "another signature" to photoshop(resource(0x0425, ByteArray(0), signature = "8BIX")),
            "a resource longer than the block" to photoshop(resource(0x0425, ByteArray(0), size = 100)),
            "an IPTC field without its marker" to photoshop(iptc(0x00, 0x02, 0x00, 0x00, 0x02, 0x00, 0x04)),
            "an IPTC field longer than its data" to photoshop(iptc(0x1C, 0x02, 0x00, 0x00, 0x10)),
            "an IPTC field in another record" to photoshop(iptc(0x1C, 0x03, 0x5A, 0x00, 0x02, 0x41, 0x42)),
            "an IPTC field of extended size" to
                photoshop(resource(0x0404, byteArrayOf(0x1C, 0x02, 0x00, 0x80.toByte(), 0x04) + ByteArray(0x8004))),
        ).forEach { (case, block) -> assertEquals(setOf(Other), categoriesOf(inserted(photo, 156, block)), case) }
    }

    @Test
    fun `a Photoshop block with resources besides IPTC is other details`() {
        // Resource 0x03ED (resolution info), eight bytes of data.
        val resource = "8BIM".encodeToByteArray() + byteArrayOf(0x03, 0xED.toByte(), 0, 0, 0, 0, 0, 8) + ByteArray(8)
        val block = segment(0xED, "Photoshop 3.0".encodeToByteArray() + 0 + resource)
        assertEquals(setOf(Other), categoriesOf(inserted(photo, 156, block)))
    }

    @Test
    fun `a Photoshop block that cannot be read is other details`() {
        val block = segment(0xED, "Photoshop 3.0".encodeToByteArray() + 0 + "8BIM".encodeToByteArray() + 4)
        assertEquals(setOf(Other), categoriesOf(inserted(photo, 156, block)))
    }
}
