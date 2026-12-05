package dev.ehsanfahad.darkchamber.feature.vault

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.vault.RangeReader

/**
 * An item's plaintext served by position, as the vault's range reader serves it. [onRead] runs before
 * each read and may answer instead (a lock, a failed check); [closes] counts closes.
 */
internal class BytesRangeReader(
    private val bytes: ByteArray,
    private val onRead: (position: Long) -> Outcome<Int>? = { null },
) : RangeReader {
    var closes = 0
        private set
    var reads = 0
        private set

    override val length: Long get() = bytes.size.toLong()

    override fun readAt(
        position: Long,
        into: ByteArray,
        offset: Int,
        size: Int,
    ): Outcome<Int> {
        reads++
        return onRead(position) ?: copy(position, into, offset, size)
    }

    private fun copy(
        position: Long,
        into: ByteArray,
        offset: Int,
        size: Int,
    ): Outcome<Int> {
        if (position >= bytes.size) return Outcome.Ok(RangeReader.END)
        val count = minOf(size.toLong(), bytes.size - position).toInt()
        bytes.copyInto(into, offset, position.toInt(), position.toInt() + count)
        return Outcome.Ok(count)
    }

    override fun close() {
        closes++
    }
}

/**
 * A tiny PNG of [chunks] (type, data) between its header and its end, with zero checksums — the
 * scrubber's walk reads structure, not checksums. The scrubber's own suite tests real files; these
 * only need to be told apart: a text chunk keyed `Author` is an owner, `tIME` a date taken.
 */
internal fun png(vararg chunks: Pair<String, ByteArray>): ByteArray {
    val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    val header =
        ByteArray(13).also {
            it[3] = 1
            it[7] = 1
            it[8] = 8
            it[9] = 2
        }
    val all = listOf("IHDR" to header) + chunks + listOf("IDAT" to ByteArray(4), "IEND" to ByteArray(0))
    return all.fold(signature) { file, (type, data) -> file + chunk(type, data) }
}

private fun chunk(
    type: String,
    data: ByteArray,
): ByteArray {
    val size = data.size
    val length = byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte())
    return length + type.encodeToByteArray() + data + ByteArray(4)
}

/** A text chunk with [keyword] and [value]. */
internal fun text(
    keyword: String,
    value: String,
): Pair<String, ByteArray> = "tEXt" to (keyword.encodeToByteArray() + 0 + value.encodeToByteArray())

/** A last-modified time chunk. */
internal val time: Pair<String, ByteArray> = "tIME" to byteArrayOf(0x07, 0xEA.toByte(), 12, 5, 10, 0, 0)

/** A critical chunk no PNG defines: no decoder could skip it, so the file cannot be cleaned. */
internal val unknownCritical: Pair<String, ByteArray> = "ABCD" to ByteArray(2)
