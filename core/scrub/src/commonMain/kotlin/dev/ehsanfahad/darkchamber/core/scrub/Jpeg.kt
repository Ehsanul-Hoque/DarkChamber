package dev.ehsanfahad.darkchamber.core.scrub

/**
 * Plans a JPEG's cleaning (ITU T.81 Annex B): walks its segments from SOI to the main image's EOI, stepping
 * through each scan's entropy-coded data, and refuses a file that breaks the format.
 *
 * **Kept:** SOI; a JFIF header at the start that carries no thumbnail; every ICC profile part (APP2
 * `ICC_PROFILE`); Adobe's APP14 (its colour transform decides how CMYK and YCC decode); the frame, table and scan
 * segments with their image data; EOI. **Dropped:** every other APPn — Exif, XMP and extended XMP, MPF, Photoshop
 * and IPTC, vendor segments — every comment, and everything after the main image's EOI (secondary images, a
 * motion photo's video, vendor trailers), declared or not. **Added:** an Exif holding only the orientation, when
 * the first Exif turned the picture ([orientationExif]).
 *
 * The whole file is read — the end of the main image can only be found by scanning its image data — but never
 * held: [scanBuffer] bytes at a time.
 */
internal fun ScrubReader.planJpeg(scanBuffer: Int): ScrubPlan {
    val findings = JpegFindings()
    var position = SOI_BYTES.toLong()
    var framed = false
    var scanned = false
    while (true) {
        position = skipFill(position)
        val code = byte(position + 1)
        if (code == EOI) {
            ensureWellFormed(scanned)
            val imageEnd = position + MARKER_BYTES
            if (imageEnd < length) findings.drop(imageEnd, length, trailerCategories(imageEnd, scanBuffer))
            return findings.plan()
        }
        val end = segmentEnd(position)
        position =
            when {
                code == SOS -> {
                    ensureWellFormed(framed)
                    scanned = true
                    scanEnd(end, scanBuffer)
                }

                code in FRAMES -> {
                    framed = true
                    end
                }

                code in TABLES -> {
                    end
                }

                code in APP0..APP15 || code == COM -> {
                    metadataSegment(code, position, end, findings)
                    end
                }

                else -> {
                    throw ScrubProblem(CouldNotCleanReason.Malformed)
                }
            }
    }
}

/** What a JPEG's walk has decided so far: the edits, the kinds of detail they remove, and the orientation. */
internal class JpegFindings {
    private val edits = mutableListOf<ScrubEdit>()
    private val categories = mutableSetOf<ScrubCategory>()

    /** The first Exif's reading: its orientation decides what replaces it. */
    var exif: ExifReading? = null

    /** Where an orientation Exif goes: after a kept JFIF header, else after SOI. */
    var orientationAt: Long = SOI_BYTES.toLong()

    fun drop(
        start: Long,
        end: Long,
        found: Set<ScrubCategory>,
    ) {
        edits += ScrubEdit(start, end, ByteArray(0))
        categories += found
    }

    fun plan(): ScrubPlan {
        val orientation = exif?.orientation ?: 1
        val all =
            if (orientation == 1) {
                edits
            } else {
                val payload = orientationExif(orientation)
                edits + ScrubEdit(orientationAt, orientationAt, segmentHeader(APP1, payload.size) + payload)
            }
        // In file order; an insertion before a range starting where it does.
        return ScrubPlan(ScrubFormat.Jpeg, all.sortedWith(compareBy({ it.start }, { it.end })), categories.toSet())
    }
}

/**
 * The end of the segment whose marker is at [position], counted as a part. A length shorter than its own field is
 * malformed. (One reaching past the file needs no check here: whatever reads next — the segment's payload, its scan,
 * or the next marker — reads at or past its end and is refused by the read. A restart or TEM marker outside a scan
 * has no length; whatever follows is read as one, and the marker is then refused with every other code no segment
 * list names.)
 */
private fun ScrubReader.segmentEnd(position: Long): Long {
    countPart()
    val size = u16(bytes(position + MARKER_BYTES, U16_BYTES), 0)
    ensureWellFormed(size >= U16_BYTES)
    return position + MARKER_BYTES + size
}

/**
 * The position of the marker at [position], past any fill bytes (0xFF bytes that may precede a marker, T.81
 * B.1.1.2) — each counted as a part, so a file of nothing but fill cannot keep the walk going. Anything but 0xFF
 * where a marker should be is malformed.
 */
private fun ScrubReader.skipFill(position: Long): Long {
    ensureWellFormed(byte(position) == MARKER)
    var at = position
    while (byte(at + 1) == MARKER) {
        countPart()
        at++
    }
    return at
}

/**
 * Where the entropy-coded data starting at [from] ends: the first 0xFF followed by neither a stuffed 0x00 nor a
 * restart marker (T.81 B.1.1.5, F.1.2.3), read [bufferSize] bytes at a time. When that 0xFF is fill before the
 * marker, [skipFill] steps over it. A file that ends first is malformed.
 */
private fun ScrubReader.scanEnd(
    from: Long,
    bufferSize: Int,
): Long {
    var position = from
    while (true) {
        val size = minOf(bufferSize.toLong(), length - position).toInt()
        // A marker is two bytes; a scan that leaves fewer has no end.
        ensureWellFormed(size >= MARKER_BYTES)
        val chunk = bytes(position, size)
        try {
            // Each byte with the one after it; the second byte of a stuffed pair or a restart marker is never 0xFF,
            // so looking at it again finds nothing.
            for (i in 0 until size - 1) {
                val next = chunk[i + 1].toInt() and BYTE
                val marker = chunk[i].toInt() and BYTE == MARKER && next != STUFFED && next !in RST0..RST7
                if (marker) return position + i
            }
            // Resume at the last byte, whose partner is in the next piece.
            position += size - 1
        } finally {
            chunk.fill(0)
        }
    }
}

/**
 * What follows the main image from [from] to the end: Extra images when it holds the start of a JPEG or of an
 * MP4-family video (`ftyp`), Other when it holds anything but zeros, nothing when it is all zero padding.
 */
private fun ScrubReader.trailerCategories(
    from: Long,
    bufferSize: Int,
): Set<ScrubCategory> {
    var anything = false
    var position = from
    // Pieces overlap by a signature's length less one, so a signature split between two is still seen.
    val overlap = TRAILER_SIGNATURES.maxOf { it.size } - 1
    while (position < length) {
        val size = minOf(maxOf(bufferSize, overlap + 1).toLong(), length - position).toInt()
        val chunk = bytes(position, size)
        try {
            if (TRAILER_SIGNATURES.any { chunk.contains(it) }) return setOf(ScrubCategory.ExtraImages)
            anything = anything || chunk.any { it.toInt() != 0 }
        } finally {
            chunk.fill(0)
        }
        if (position + size == length) break
        position += size - overlap
    }
    return if (anything) setOf(ScrubCategory.Other) else emptySet()
}

private fun ByteArray.contains(signature: ByteArray): Boolean =
    (0..size - signature.size).any { at -> signature.indices.all { this[at + it] == signature[it] } }

/** A segment's marker and length field, for a payload of [payloadSize] bytes. */
private fun segmentHeader(
    code: Int,
    payloadSize: Int,
): ByteArray {
    val length = payloadSize + U16_BYTES
    return byteArrayOf(MARKER.toByte(), code.toByte(), (length shr Byte.SIZE_BITS).toByte(), length.toByte())
}

private fun ScrubReader.byte(position: Long): Int = bytes(position, 1)[0].toInt() and BYTE

/** The start of a JPEG (SOI and the next marker's 0xFF), and an MP4-family file's `ftyp` box type. */
private val TRAILER_SIGNATURES =
    listOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()), "ftyp".encodeToByteArray())

private const val BYTE = 0xFF
private const val MARKER = 0xFF

/** A marker's two bytes: 0xFF and its code. */
internal const val MARKER_BYTES = 2
internal const val SOI_BYTES = 2

/** A 0x00 after 0xFF in entropy-coded data: the 0xFF is data, not a marker. */
private const val STUFFED = 0x00
private const val RST0 = 0xD0
private const val RST7 = 0xD7
private const val EOI = 0xD9
private const val SOS = 0xDA
internal const val APP0 = 0xE0
internal const val APP1 = 0xE1
internal const val APP2 = 0xE2
internal const val APP13 = 0xED
internal const val APP14 = 0xEE
private const val APP15 = 0xEF
private const val COM = 0xFE

/** Frame headers: SOF0–3, 5–7, 9–11, 13–15 (0xC4, 0xC8 and 0xCC are not frames). */
private val FRAMES = (0xC0..0xCF).toSet() - setOf(0xC4, 0xC8, 0xCC)

/** The other segments a decoder needs: DHT, DAC, DQT, DNL, DRI, DHP, EXP. */
private val TABLES = setOf(0xC4, 0xCC, 0xDB, 0xDC, 0xDD, 0xDE, 0xDF)
