package dev.ehsanfahad.darkchamber.core.scrub

/** The kinds of metadata item the scrubber overwrites in a HEIF image. */
internal enum class MetadataItem { Exif, Xmp }

/** What overwriting one metadata item means: the bytes that replace it, and the kinds of detail it held. */
internal class Overwrite(
    val replacement: ByteArray,
    val categories: Set<ScrubCategory>,
)

/**
 * Reads the [kind] item lying in [ranges] (read into one array, zeroed after) and answers its overwrite:
 *
 * - **Exif** (ISO/IEC 23008-12 Annex A: a 32-bit offset to the TIFF header, then the block) — the block's categories
 *   ([readExif]); replaced by the TIFF header's offset 6, `Exif` and two NULs and [orientationTiff] when the block
 *   turned the picture — exactly what exiftool writes for an orientation alone — else by an empty TIFF; whichever
 *   first fits, zero-padded to the item's length, or zeros when neither fits. The picture's own turn is its `irot`
 *   property, which stays; the orientation is kept for readers that follow Exif instead.
 * - **XMP** — [xmpCategories]; replaced by an empty packet whose padding (spaces, as XMP pads) fills the item, or by
 *   spaces alone when even an empty packet does not fit. (An XMP item with a content encoding reads as Other, its
 *   bytes being compressed, and its replacement is then not what the encoding says; the picture is unaffected.)
 */
internal fun ScrubReader.overwrite(
    kind: MetadataItem,
    ranges: List<Pair<Long, Long>>,
): Overwrite {
    val size = ranges.sumOf { (start, end) -> end - start }.toInt()
    val data = ByteArray(size)
    var at = 0
    ranges.forEach { (start, end) ->
        bytes(start, (end - start).toInt(), data, at)
        at += (end - start).toInt()
    }
    return try {
        when (kind) {
            MetadataItem.Exif -> itemExif(data).let { Overwrite(exifReplacement(size, it.orientation), it.categories) }
            MetadataItem.Xmp -> Overwrite(xmpReplacement(size), xmpCategories(data))
        }
    } finally {
        data.fill(0)
    }
}

/** An Exif item's block, read where its header offset says; an offset outside the item is a damaged block. */
private fun itemExif(data: ByteArray): ExifReading {
    val damaged = ExifReading(1, setOf(ScrubCategory.Other))
    if (data.size < U32_BYTES) return damaged
    val offset = u32(data, 0)
    return if (offset > data.size - U32_BYTES) damaged else readExif(data, U32_BYTES + offset.toInt())
}

private fun exifReplacement(
    size: Int,
    orientation: Int,
): ByteArray {
    val header = byteArrayOf(0, 0, 0, EXIF_IDENTIFIER.size.toByte()) + EXIF_IDENTIFIER
    val turned = orientation.takeIf { it != 1 }?.let(::orientationTiff)
    val forms = listOfNotNull(turned, emptyTiff()).map { header + it }
    val form = forms.firstOrNull { it.size <= size } ?: ByteArray(0)
    return form + ByteArray(size - form.size)
}

private fun xmpReplacement(size: Int): ByteArray {
    val room = size - EMPTY_PACKET_HEAD.length - EMPTY_PACKET_TAIL.length
    val packet = if (room < 0) " ".repeat(size) else EMPTY_PACKET_HEAD + " ".repeat(room) + EMPTY_PACKET_TAIL
    return packet.encodeToByteArray()
}

/** An XMP packet with nothing in it (XMP Specification Part 3 §7.3), before and after its padding. */
private const val EMPTY_PACKET_HEAD =
    "<?xpacket begin=\"\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?><x:xmpmeta xmlns:x=\"adobe:ns:meta/\"/>"
private const val EMPTY_PACKET_TAIL = "<?xpacket end=\"w\"?>"
