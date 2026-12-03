package dev.ehsanfahad.darkchamber.core.scrub

/**
 * Decides the APPn or comment segment from [start] to [end]: kept as it is, or dropped with the kinds of detail
 * it held recorded in [findings] (and, for the first Exif, its reading).
 */
internal fun ScrubReader.metadataSegment(
    code: Int,
    start: Long,
    end: Long,
    findings: JpegFindings,
) {
    if (keeps(code, start, end)) {
        if (code == APP0) findings.orientationAt = end
        return
    }
    val dropped = dropped(code, start, end)
    findings.drop(start, end, dropped.categories)
    if (findings.exif == null) findings.exif = dropped.exif
}

/** Whether the APPn or comment segment from [start] to [end] is one the cleaned file keeps. */
private fun ScrubReader.keeps(
    code: Int,
    start: Long,
    end: Long,
): Boolean {
    val payload = start + MARKER_BYTES + U16_BYTES
    return when (code) {
        APP0 -> start == SOI_BYTES.toLong() && isPlainJfif(payload, end)
        APP2 -> startsWith(payload, end, ICC_PROFILE)
        APP14 -> startsWith(payload, end, ADOBE)
        else -> false
    }
}

/**
 * A JFIF header with no thumbnail: exactly its fixed fields, thumbnail width and height both 0 (JFIF 1.02). A
 * thumbnail is a second picture of the photo, perhaps from before an edit, so a header carrying one goes whole.
 */
private fun ScrubReader.isPlainJfif(
    payload: Long,
    end: Long,
): Boolean {
    if (end - payload != JFIF_FIELDS.toLong() || !startsWith(payload, end, JFIF)) return false
    val thumbnail = bytes(payload + JFIF_FIELDS - U16_BYTES, U16_BYTES)
    return thumbnail[0].toInt() == 0 && thumbnail[1].toInt() == 0
}

private fun ScrubReader.startsWith(
    from: Long,
    end: Long,
    signature: ByteArray,
): Boolean = end - from >= signature.size && bytes(from, signature.size).contentEquals(signature)

/** What a dropped segment held: the kinds of detail, and its Exif reading when it was an Exif segment. */
private class Dropped(
    val categories: Set<ScrubCategory>,
    val exif: ExifReading? = null,
)

private val OTHER = Dropped(setOf(ScrubCategory.Other))

/**
 * What the dropped APPn or comment segment from [start] to [end] held. Exif, XMP and Photoshop blocks are read
 * for their kinds of detail ([readExif], [xmpCategories], [photoshopCategories]); a JFIF header's thumbnail and an
 * MPF index's images are Extra images; any other segment with content is Other, and an empty one is nothing.
 */
private fun ScrubReader.dropped(
    code: Int,
    start: Long,
    end: Long,
): Dropped {
    val payloadStart = start + MARKER_BYTES + U16_BYTES
    val payload = bytes(payloadStart, (end - payloadStart).toInt())
    return try {
        when {
            payload.isEmpty() -> Dropped(emptySet())
            code == APP0 -> jfifDropped(payload)
            code == APP1 -> app1Dropped(payload)
            code == APP2 && payload.startsWith(MPF) -> Dropped(setOf(ScrubCategory.ExtraImages))
            code == APP13 && payload.startsWith(PHOTOSHOP) -> photoshopDropped(payload)
            else -> OTHER
        }
    } finally {
        payload.fill(0)
    }
}

/** A dropped APP0: a JFIF header (a later one, or one with a thumbnail), or anything else (JFXX, vendors). */
private fun jfifDropped(payload: ByteArray): Dropped {
    if (!payload.startsWith(JFIF) || payload.size < JFIF_FIELDS) return OTHER
    val thumbnail =
        payload.size > JFIF_FIELDS || payload[JFIF_FIELDS - 2].toInt() != 0 || payload[JFIF_FIELDS - 1].toInt() != 0
    return Dropped(if (thumbnail) setOf(ScrubCategory.ExtraImages) else emptySet())
}

/** A dropped APP1: Exif, XMP or an extended XMP part, or a vendor's block. */
private fun app1Dropped(payload: ByteArray): Dropped =
    when {
        payload.startsWith(EXIF_IDENTIFIER) -> {
            readExif(payload, EXIF_IDENTIFIER.size).let { Dropped(it.categories, it) }
        }

        payload.startsWith(XMP) || payload.startsWith(EXTENDED_XMP) -> {
            Dropped(xmpCategories(payload))
        }

        else -> {
            OTHER
        }
    }

/** A dropped APP13 holding Photoshop's image resources. */
private fun photoshopDropped(payload: ByteArray): Dropped = Dropped(photoshopCategories(payload, PHOTOSHOP.size))

private fun ByteArray.startsWith(signature: ByteArray): Boolean =
    size >= signature.size && signature.indices.all { this[it] == signature[it] }

/** NUL-terminated identifiers at the start of an APPn payload. */
private val JFIF = "JFIF".encodeToByteArray() + 0
private val ICC_PROFILE = "ICC_PROFILE".encodeToByteArray() + 0
private val ADOBE = "Adobe".encodeToByteArray()
private val XMP = "http://ns.adobe.com/xap/1.0/".encodeToByteArray() + 0
private val EXTENDED_XMP = "http://ns.adobe.com/xmp/extension/".encodeToByteArray() + 0
private val MPF = "MPF".encodeToByteArray() + 0
private val PHOTOSHOP = "Photoshop 3.0".encodeToByteArray() + 0

/** A JFIF APP0's fixed fields: identifier, version, units, two densities, thumbnail width and height. */
private const val JFIF_FIELDS = 14
