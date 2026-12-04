package dev.ehsanfahad.darkchamber.core.scrub

/**
 * What the scrubber needs from an Exif block (a TIFF structure, CIPA DC-008 §4.5): the orientation a viewer turns
 * the picture by, and the kinds of detail the block holds. Exif is always removed whole; this reading only decides
 * what replaces it and what the export dialog lists.
 */
internal class ExifReading(
    /** 1–8 as in TIFF's Orientation tag; 1 when absent, out of range or unreadable. */
    val orientation: Int,
    val categories: Set<ScrubCategory>,
)

/**
 * Reads the TIFF structure from [tiffStart] in [data] — never past its end: the first IFD (the main image), the Exif
 * IFD and the GPS IFD it points at, and the second IFD (a thumbnail). Each IFD is visited once, so a block cannot
 * loop the reading.
 *
 * Categories, by tag: **Location** — any GPS tag but its version; **Camera make and model** — Make, Model, LensMake,
 * LensModel; **Date taken** — DateTime, DateTimeOriginal, DateTimeDigitized, the three OffsetTime and three
 * SubSecTime tags; **Software** — Software, HostComputer; **Owner or serial number** — Artist, Copyright, XPAuthor,
 * CameraOwnerName, BodySerialNumber, LensSerialNumber, ImageUniqueID; **Extra images** — a thumbnail in the second
 * IFD. Tags describing only how the picture is stored (sizes, resolution, colour space, orientation, versions,
 * pointers) are none; every other tag (camera settings, descriptions, maker notes…) is **Other**. A block too
 * damaged to read gives orientation 1 — what a viewer would show too — and adds Other.
 */
internal fun readExif(
    data: ByteArray,
    tiffStart: Int,
): ExifReading {
    val found = mutableSetOf<ScrubCategory>()
    var orientation = 1
    try {
        val reader = TiffReader(data, tiffStart)
        val firstAt = reader.firstIfd()
        val first = reader.entries(firstAt)
        first
            .firstOrNull { it.tag == ORIENTATION && it.type == SHORT && it.count == 1L }
            ?.let { reader.u16(it.valueAt) }
            ?.takeIf { it in 1..MAX_ORIENTATION }
            ?.let { orientation = it }
        found += first.mapNotNull { IMAGE_TAGS.categoryOf(it.tag) }
        first.firstOrNull { it.tag == EXIF_IFD }?.let { pointer ->
            found += reader.entries(reader.pointee(pointer)).mapNotNull { EXIF_TAGS.categoryOf(it.tag) }
        }
        first.firstOrNull { it.tag == GPS_IFD }?.let { pointer ->
            if (reader.entries(reader.pointee(pointer)).any { it.tag != GPS_VERSION }) found += ScrubCategory.Location
        }
        reader.nextIfd(firstAt)?.let { second ->
            val thumbnail = reader.entries(second)
            found += thumbnail.mapNotNull { IMAGE_TAGS.categoryOf(it.tag) }
            if (thumbnail.any { it.tag == THUMBNAIL_DATA }) found += ScrubCategory.ExtraImages
        }
    } catch (_: TiffDamaged) {
        found += ScrubCategory.Other
    }
    return ExifReading(orientation, found)
}

/** A tag's category: its own, none when it only describes storage ([quiet]), or Other. */
private class TagMap(
    val named: Map<Int, ScrubCategory>,
    val quiet: Set<Int>,
) {
    fun categoryOf(tag: Int): ScrubCategory? = named[tag] ?: if (tag in quiet) null else ScrubCategory.Other
}

/** Tags of the main image's IFD and of the thumbnail's (TIFF 6.0; CIPA DC-008 §4.6.4–4.6.5). */
private val IMAGE_TAGS =
    TagMap(
        named =
            mapOf(
                0x010F to ScrubCategory.CameraMakeModel,
                0x0110 to ScrubCategory.CameraMakeModel,
                0x0131 to ScrubCategory.Software,
                0x013C to ScrubCategory.Software,
                0x0132 to ScrubCategory.DateTaken,
                0x013B to ScrubCategory.OwnerSerial,
                0x8298 to ScrubCategory.OwnerSerial,
                0x9C9D to ScrubCategory.OwnerSerial,
            ),
        quiet =
            setOf(
                0x0100,
                0x0101,
                0x0102,
                0x0103,
                0x0106,
                0x0112,
                0x0115,
                0x011A,
                0x011B,
                0x011C,
                0x0128,
                0x013E,
                0x013F,
                0x0201,
                0x0202,
                0x0211,
                0x0212,
                0x0213,
                0x0214,
                0x8769,
                0x8825,
            ),
    )

/** Tags of the Exif IFD (CIPA DC-008 §4.6.5). */
private val EXIF_TAGS =
    TagMap(
        named =
            listOf(
                0x9003,
                0x9004,
                0x9010,
                0x9011,
                0x9012,
                0x9290,
                0x9291,
                0x9292,
            ).associateWith { ScrubCategory.DateTaken } +
                listOf(0xA420, 0xA430, 0xA431, 0xA435).associateWith { ScrubCategory.OwnerSerial } +
                listOf(0xA433, 0xA434).associateWith { ScrubCategory.CameraMakeModel },
        quiet = setOf(0x9000, 0x9101, 0xA000, 0xA001, 0xA002, 0xA003, 0xA005),
    )

/**
 * The thumbnail's data: JPEGInterchangeFormat. (An uncompressed thumbnail's strip tags are not listed as storage,
 * so one is reported as Other — it goes either way.)
 */
private const val THUMBNAIL_DATA = 0x0201
private const val EXIF_IFD = 0x8769
private const val GPS_IFD = 0x8825
private const val GPS_VERSION = 0x0000

/**
 * A minimal Exif block holding [orientation] and nothing else, as the bytes after an APP1 marker's length: `Exif`
 * with its two NULs, then [orientationTiff].
 */
internal fun orientationExif(orientation: Int): ByteArray = EXIF_IDENTIFIER + orientationTiff(orientation)

/**
 * A big-endian TIFF structure holding [orientation] and nothing else: one IFD of two entries — Orientation, and
 * YCbCrPositioning 1 (centred), which `exiftool -validate` requires of a JPEG's Exif and which describes the
 * picture, not where or by whom it was made. It is byte for byte what exiftool writes into a PNG's `eXIf` for
 * `-Orientation#=N`.
 */
internal fun orientationTiff(orientation: Int): ByteArray {
    val out = mutableListOf<Byte>()

    fun u16(value: Int) {
        out += (value shr Byte.SIZE_BITS).toByte()
        out += value.toByte()
    }

    fun u32(value: Int) {
        u16(value ushr Short.SIZE_BITS)
        u16(value and SHORT_MASK)
    }
    out += BIG_ENDIAN.toList()
    u16(TIFF_MAGIC)
    u32(TIFF_HEADER)
    // One IFD of two entries.
    u16(2)
    listOf(ORIENTATION to orientation, Y_CB_CR_POSITIONING to CENTRED).forEach { (tag, value) ->
        u16(tag)
        u16(SHORT)
        u32(1)
        u16(value)
        u16(0)
    }
    u32(0)
    return out.toByteArray()
}

/** A big-endian TIFF structure holding nothing: its header and one IFD of no entries with no next IFD. */
internal fun emptyTiff(): ByteArray =
    BIG_ENDIAN + byteArrayOf(0, TIFF_MAGIC.toByte(), 0, 0, 0, TIFF_HEADER.toByte()) + ByteArray(U16_BYTES + U32_BYTES)

/** An Exif APP1 payload's identifier: `Exif` and two NULs (CIPA DC-008 §4.7.2). */
internal val EXIF_IDENTIFIER: ByteArray = "Exif".encodeToByteArray() + 0 + 0

/** A TIFF structure that cannot be read: thrown and caught inside this file only. */
private class TiffDamaged : Exception()

/** One IFD entry: its tag, type, count, and where its value (or the offset to it) sits. */
private class IfdEntry(
    val tag: Int,
    val type: Int,
    val count: Long,
    val valueAt: Int,
)

/**
 * Reads the TIFF structure that starts at [base] in [data], in either byte order (TIFF 6.0 §2). Positions are
 * from [base], as TIFF's own offsets are; anything outside the structure is refused.
 */
private class TiffReader(
    private val data: ByteArray,
    private val base: Int,
) {
    private val size = data.size - base

    private val littleEndian: Boolean =
        when {
            size < BYTE_ORDER -> throw TiffDamaged()
            data[base] == LITTLE_ENDIAN[0] && data[base + 1] == LITTLE_ENDIAN[1] -> true
            data[base] == BIG_ENDIAN[0] && data[base + 1] == BIG_ENDIAN[1] -> false
            else -> throw TiffDamaged()
        }

    fun firstIfd(): Int {
        if (u16(BYTE_ORDER) != TIFF_MAGIC) throw TiffDamaged()
        return offset(u32(U32_BYTES))
    }

    /** The entries of the IFD at [at]; an entry past the end is refused when it is read. */
    fun entries(at: Int): List<IfdEntry> {
        val count = u16(at)
        val first = at + U16_BYTES
        return (0 until count).map { i ->
            val entry = first + i * ENTRY_BYTES
            IfdEntry(u16(entry), u16(entry + U16_BYTES), u32(entry + U32_BYTES), entry + VALUE_FIELD)
        }
    }

    /** The IFD a pointer entry (one LONG offset) points at. */
    fun pointee(pointer: IfdEntry): Int = offset(u32(pointer.valueAt))

    /** The IFD after the one at [ifd], or null when its next-IFD offset is 0. */
    fun nextIfd(ifd: Int): Int? {
        val next = u32(ifd + U16_BYTES + u16(ifd) * ENTRY_BYTES)
        return if (next == 0L) null else offset(next)
    }

    fun u16(at: Int): Int = number(at, U16_BYTES).toInt()

    fun u32(at: Int): Long = number(at, U32_BYTES)

    /**
     * A 32-bit offset as a position. Not checked here: one past the structure is refused when it is read, and one
     * past [Int.MAX_VALUE] turns negative, which the read refuses too.
     */
    private fun offset(value: Long): Int = value.toInt()

    private fun number(
        at: Int,
        width: Int,
    ): Long {
        if (at < 0 || at.toLong() + width > size) throw TiffDamaged()
        return if (littleEndian) littleEndian(data, base + at, width) else bigEndian(data, base + at, width)
    }
}

private val LITTLE_ENDIAN = "II".encodeToByteArray()
private val BIG_ENDIAN = "MM".encodeToByteArray()
private const val TIFF_MAGIC = 42

/** TIFF's byte-order mark: `II` or `MM`. */
private const val BYTE_ORDER = 2

/** A TIFF header's size: byte order, magic number, first IFD's offset. */
private const val TIFF_HEADER = 8
private const val ENTRY_BYTES = 12

/** Where an entry's value or value offset starts: after its tag, type and count. */
private const val VALUE_FIELD = 8
private const val SHORT = 3
private const val SHORT_MASK = 0xFFFF
private const val ORIENTATION = 0x0112
private const val MAX_ORIENTATION = 8
private const val Y_CB_CR_POSITIONING = 0x0213
private const val CENTRED = 1
