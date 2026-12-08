package dev.ehsanfahad.darkchamber.core.scrub

/**
 * Plans a PNG's cleaning (PNG specification, third edition, §5): walks its chunks from IHDR to IEND, reading each
 * chunk's header and only the data of a chunk it drops, and refuses a file that breaks the format.
 *
 * **Kept:** the chunks in [KEPT] — the picture, its colour and light, an animation's frames. **Dropped:** every
 * other ancillary chunk — text (`tEXt`, `zTXt`, `iTXt`, which also carries XMP), the time (`tIME`), chunks no
 * specification here names — and everything after IEND. A critical chunk not in [KEPT] is one no decoder of this
 * PNG could skip, so the file is refused. **Rewritten:** the first `eXIf`, in its place, to the orientation alone
 * when it turns the picture ([orientationTiff]); dropped otherwise, as is any later one.
 */
internal fun ScrubReader.planPng(scanBuffer: Int): ScrubPlan {
    val findings = PngFindings()
    var position = PNG_SIGNATURE_BYTES.toLong()
    var first = true
    while (true) {
        val chunk = chunkAt(position)
        // IHDR comes first, and only first.
        ensureWellFormed(first == (chunk.type == IHDR))
        first = false
        when {
            chunk.type == IEND -> {
                if (chunk.end < length) findings.drop(chunk.end, length, trailerCategories(chunk.end, scanBuffer))
                return findings.plan()
            }

            chunk.type in KEPT -> {}

            chunk.isCritical -> {
                throw ScrubProblem(CouldNotCleanReason.Malformed)
            }

            chunk.type == EXIF -> {
                findings.exif(chunk, readExifChunk(chunk))
            }

            else -> {
                findings.drop(chunk.start, chunk.end, droppedCategories(chunk))
            }
        }
        position = chunk.end
    }
}

/** What a PNG's walk has decided so far: the edits, in file order, and the kinds of detail they remove. */
private class PngFindings {
    private val edits = mutableListOf<ScrubEdit>()
    private val categories = mutableSetOf<ScrubCategory>()
    private var exifSeen = false

    fun drop(
        start: Long,
        end: Long,
        found: Set<ScrubCategory>,
    ) {
        edits += ScrubEdit(start, end, ByteArray(0))
        categories += found
    }

    /**
     * An `eXIf` [chunk] read as [reading]: the first is replaced by its orientation alone when it turns the picture.
     */
    fun exif(
        chunk: PngChunk,
        reading: ExifReading,
    ) {
        val turned = !exifSeen && reading.orientation != 1
        exifSeen = true
        val replacement = if (turned) pngChunkBytes(EXIF, orientationTiff(reading.orientation)) else ByteArray(0)
        edits += ScrubEdit(chunk.start, chunk.end, replacement)
        categories += reading.categories
    }

    fun plan(): ScrubPlan = ScrubPlan(ScrubFormat.Png, edits.toList(), categories.toSet())
}

/**
 * An `eXIf` chunk's TIFF structure, read. Its data must start with the TIFF header: one that starts otherwise —
 * some writers put a JPEG's `Exif` and two NULs first — is read as damaged, Other with no orientation, which is how
 * the platforms' decoders treat it too (ImageIO shows such a file unturned, and Android's `ExifInterface` refuses
 * it). One larger than [ScrubLimits.maxRead] cannot be read for its orientation, and dropping it unread could leave
 * the picture turned the wrong way, so the file is refused.
 */
private fun ScrubReader.readExifChunk(chunk: PngChunk): ExifReading {
    if (chunk.dataSize > limits.maxRead) throw ScrubProblem(CouldNotCleanReason.LimitExceeded)
    val data = bytes(chunk.dataStart, chunk.dataSize.toInt())
    return try {
        readExif(data, 0)
    } finally {
        data.fill(0)
    }
}

/** A whole chunk of [type] holding [data]: its length, type, data and CRC. */
private fun pngChunkBytes(
    type: String,
    data: ByteArray,
): ByteArray {
    val typed = type.encodeToByteArray() + data
    return bigEndianBytes(data.size) + typed + bigEndianBytes(crc32(typed))
}

private fun bigEndianBytes(value: Int): ByteArray =
    ByteArray(U32_BYTES) { (value ushr (Byte.SIZE_BITS * (U32_BYTES - 1 - it))).toByte() }

/** The CRC-32 a PNG chunk ends with, over its type and data (§5.5; ISO 3309). */
private fun crc32(bytes: ByteArray): Int {
    var crc = -1
    for (b in bytes) crc = CRC_TABLE[(crc xor b.toInt()) and BYTE_MASK] xor (crc ushr Byte.SIZE_BITS)
    return crc.inv()
}

private val CRC_TABLE =
    IntArray(BYTE_VALUES) { n ->
        (0 until Byte.SIZE_BITS).fold(n) { c, _ -> if (c and 1 != 0) CRC_POLYNOMIAL xor (c ushr 1) else c ushr 1 }
    }

/** The CRC's polynomial, bit-reversed (§5.5). */
private const val CRC_POLYNOMIAL = 0xEDB88320.toInt()
private const val BYTE_VALUES = 256
private const val BYTE_MASK = 0xFF
private const val EXIF = "eXIf"

/** One chunk: where it starts and ends (its length, type, data and CRC), and its type. */
internal class PngChunk(
    val start: Long,
    val end: Long,
    val type: String,
) {
    /** A chunk a decoder must understand: its type's first letter is upper case (§5.4). */
    val isCritical: Boolean get() = type[0] in 'A'..'Z'

    val dataStart: Long get() = start + CHUNK_HEADER

    val dataSize: Long get() = end - start - CHUNK_HEADER - CRC_BYTES
}

/**
 * The chunk at [position], counted as a part. Its type must be four ASCII letters (§5.3) and it must end inside
 * the file.
 */
private fun ScrubReader.chunkAt(position: Long): PngChunk {
    countPart()
    val header = bytes(position, CHUNK_HEADER)
    val type = fourCc(header, U32_BYTES)
    ensureWellFormed(type.all { it in 'A'..'Z' || it in 'a'..'z' })
    val end = position + CHUNK_HEADER + u32(header, 0) + CRC_BYTES
    ensureWellFormed(end <= length)
    return PngChunk(position, end, type)
}

/**
 * The chunks a cleaned PNG keeps: the picture (IHDR, PLTE, IDAT — and IEND, which ends the walk before this list is
 * asked), how its colours and light are to be shown (tRNS, cHRM, gAMA, iCCP, sBIT, sRGB, cICP, mDCV, cLLI, bKGD,
 * pHYs) and an animated PNG's frames (acTL, fcTL, fdAT). None says where, when or by whom the picture was made.
 */
private val KEPT =
    setOf(
        "IHDR",
        "PLTE",
        "IDAT",
        "tRNS",
        "cHRM",
        "gAMA",
        "iCCP",
        "sBIT",
        "sRGB",
        "cICP",
        "mDCV",
        "cLLI",
        "bKGD",
        "pHYs",
        "acTL",
        "fcTL",
        "fdAT",
    )

private const val IHDR = "IHDR"
private const val IEND = "IEND"

/** The eight bytes every PNG starts with. */
private const val PNG_SIGNATURE_BYTES = 8

/** A chunk's length and type. */
private const val CHUNK_HEADER = 8
private const val CRC_BYTES = 4
