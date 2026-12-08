package dev.ehsanfahad.darkchamber.core.scrub

/**
 * What follows a picture's end (a JPEG's EOI, a PNG's IEND) from [from] to the end of the file — always dropped:
 * Extra images when it holds the start of a JPEG or of an MP4-family video (`ftyp`), as a motion photo or a
 * vendor's second picture does; Other when it holds anything but zeros; nothing when it is all zero padding. Read
 * [bufferSize] bytes at a time, each piece zeroed after use.
 */
internal fun ScrubReader.trailerCategories(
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

/** The start of a JPEG (SOI and the next marker's 0xFF), and an MP4-family file's `ftyp` box type. */
private val TRAILER_SIGNATURES =
    listOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()), "ftyp".encodeToByteArray())
