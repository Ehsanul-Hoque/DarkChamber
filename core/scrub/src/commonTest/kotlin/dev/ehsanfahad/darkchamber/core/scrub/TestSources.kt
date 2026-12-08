package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError

/**
 * A [ScrubSource] over [bytes] that records every read it is asked for, and can fail the read that
 * would start at or past [failFrom] — the way the vault's reader refuses once the vault has locked.
 */
internal class ArraySource(
    private val bytes: ByteArray,
    private val failFrom: Long = Long.MAX_VALUE,
    private val failure: VaultError = VaultError.Io(IllegalStateException("stopped")),
) : ScrubSource {
    /** Each read's (position, size) in the order asked. */
    val reads = mutableListOf<Pair<Long, Int>>()

    /** Every array a read was asked to fill, so a test can look at it once the caller is done with it. */
    val buffersFilled = mutableSetOf<ByteArray>()

    override val length: Long = bytes.size.toLong()

    @Suppress("ReturnCount") // A stand-in source answering each case where it is decided.
    override fun readAt(
        position: Long,
        into: ByteArray,
        offset: Int,
        size: Int,
    ): Outcome<Int> {
        reads += position to size
        buffersFilled += into
        if (position >= failFrom) return Outcome.Err(failure)
        if (position >= length) return Outcome.Ok(ScrubSource.END)
        val n = minOf(size.toLong(), length - position).toInt()
        bytes.copyInto(into, offset, position.toInt(), position.toInt() + n)
        return Outcome.Ok(n)
    }
}

/**
 * A source [length] bytes long whose byte at position p is [byteAt]`(p)` — nothing stored, so a test can use a
 * file far larger than anything it could hold. Each read hands back at most [maxPerRead] bytes, and the largest
 * read asked for is recorded.
 */
internal class GeneratedSource(
    override val length: Long,
    private val maxPerRead: Int = Int.MAX_VALUE,
    private val endsEarlyAt: Long = Long.MAX_VALUE,
    private val answersZero: Boolean = false,
) : ScrubSource {
    var largestAsk = 0
        private set
    var readCount = 0
        private set

    @Suppress("ReturnCount") // A stand-in source answering each case where it is decided.
    override fun readAt(
        position: Long,
        into: ByteArray,
        offset: Int,
        size: Int,
    ): Outcome<Int> {
        readCount++
        largestAsk = maxOf(largestAsk, size)
        if (answersZero) return Outcome.Ok(0)
        if (position >= minOf(length, endsEarlyAt)) return Outcome.Ok(ScrubSource.END)
        val n = minOf(size.toLong(), maxPerRead.toLong(), minOf(length, endsEarlyAt) - position).toInt()
        for (i in 0 until n) into[offset + i] = byteAt(position + i)
        return Outcome.Ok(n)
    }

    companion object {
        fun byteAt(position: Long): Byte = (position % 251).toByte()
    }
}

/** Bytes 0, 1, 2… wrapping at 251 (a prime, so no run lines up with a power-of-two buffer). */
internal fun patterned(size: Int): ByteArray = ByteArray(size) { (it % 251).toByte() }

internal fun edit(
    start: Long,
    end: Long,
    vararg replacement: Int,
): ScrubEdit = ScrubEdit(start, end, ByteArray(replacement.size) { replacement[it].toByte() })

internal fun plan(vararg edits: ScrubEdit): ScrubPlan = ScrubPlan(ScrubFormat.Jpeg, edits.toList(), emptySet())
