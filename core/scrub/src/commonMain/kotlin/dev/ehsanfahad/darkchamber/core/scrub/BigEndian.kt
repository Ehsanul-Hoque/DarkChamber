package dev.ehsanfahad.darkchamber.core.scrub

/** Widths, in bytes, of the big-endian fields the formats the scrubber reads are made of. */
internal const val U16_BYTES = 2
internal const val U32_BYTES = 4
internal const val U64_BYTES = 8

/** A four-character code: a box, brand, handler or item type. */
internal const val FOUR_CC_BYTES = 4

private const val BYTE_MASK = 0xFFL

/** The unsigned big-endian number of [width] bytes at [at]. Eight bytes past [Long.MAX_VALUE] read as negative. */
internal fun bigEndian(
    bytes: ByteArray,
    at: Int,
    width: Int,
): Long = (0 until width).fold(0L) { acc, i -> (acc shl Byte.SIZE_BITS) or (bytes[at + i].toLong() and BYTE_MASK) }

/** The unsigned little-endian number of [width] bytes at [at] (TIFF's "II" order). */
internal fun littleEndian(
    bytes: ByteArray,
    at: Int,
    width: Int,
): Long = (width - 1 downTo 0).fold(0L) { acc, i -> (acc shl Byte.SIZE_BITS) or (bytes[at + i].toLong() and BYTE_MASK) }

internal fun u16(
    bytes: ByteArray,
    at: Int,
): Long = bigEndian(bytes, at, U16_BYTES)

internal fun u32(
    bytes: ByteArray,
    at: Int,
): Long = bigEndian(bytes, at, U32_BYTES)

internal fun u64(
    bytes: ByteArray,
    at: Int,
): Long = bigEndian(bytes, at, U64_BYTES)

/** Four bytes at [at] as a box, brand, handler or item type, one character per byte. */
internal fun fourCc(
    bytes: ByteArray,
    at: Int,
): String = (at until at + FOUR_CC_BYTES).map { (bytes[it].toLong() and BYTE_MASK).toInt().toChar() }.joinToString("")

/** Refuses a structure the format does not allow, as "couldn't clean". */
internal fun ensureWellFormed(ok: Boolean) {
    if (!ok) throw ScrubProblem(CouldNotCleanReason.Malformed)
}

/** A part the format requires: present, or the structure is malformed. */
internal fun <T : Any> T?.orMalformed(): T = this ?: throw ScrubProblem(CouldNotCleanReason.Malformed)
