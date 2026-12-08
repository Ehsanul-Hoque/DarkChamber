package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** [Scrubber.apply]: a plan's edits streamed into a sink, every other byte copied unchanged. */
class ApplyTest {
    private val input = patterned(1000)

    private fun slice(
        from: Int,
        to: Int,
    ): ByteArray = input.copyOfRange(from, to)

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    private fun applied(vararg edits: ScrubEdit): ByteArray {
        val sink = Buffer()
        assertEquals(Outcome.Ok(Unit), Scrubber.apply(plan(*edits), ArraySource(input.copyOf()), sink))
        return sink.readByteArray()
    }

    @Test
    fun `a plan with no edits copies the file byte for byte`() {
        assertContentEquals(input, applied())
    }

    @Test
    fun `a drop at the start removes exactly that range`() {
        assertContentEquals(slice(100, 1000), applied(edit(0, 100)))
    }

    @Test
    fun `a drop in the middle joins what is either side of it`() {
        assertContentEquals(slice(0, 300) + slice(450, 1000), applied(edit(300, 450)))
    }

    @Test
    fun `a drop at the end removes the tail`() {
        assertContentEquals(slice(0, 900), applied(edit(900, 1000)))
    }

    @Test
    fun `an overwrite in place keeps the length and changes only its range`() {
        val out = applied(edit(10, 13, 0xAA, 0xBB, 0xCC))
        assertEquals(input.size, out.size)
        assertContentEquals(slice(0, 10) + bytes(0xAA, 0xBB, 0xCC) + slice(13, 1000), out)
    }

    @Test
    fun `an insertion adds its bytes and removes nothing`() {
        assertContentEquals(slice(0, 2) + bytes(7, 8) + slice(2, 1000), applied(edit(2, 2, 7, 8)))
    }

    @Test
    fun `an insertion at the very end appends`() {
        assertContentEquals(input + bytes(9), applied(edit(1000, 1000, 9)))
    }

    @Test
    fun `touching and adjacent edits each apply in file order`() {
        val out =
            applied(
                edit(0, 0, 1),
                edit(0, 5),
                edit(5, 8, 2, 2),
                edit(8, 8, 3),
                edit(20, 30),
                edit(999, 1000, 4),
            )
        assertContentEquals(
            bytes(1) + bytes(2, 2) + bytes(3) + slice(8, 20) + slice(30, 999) + bytes(4),
            out,
        )
    }

    @Test
    fun `dropping the whole file leaves nothing`() {
        assertContentEquals(ByteArray(0), applied(edit(0, 1000)))
    }

    /** A plan that cannot be right is refused before anything is read or written: no half-cleaned file. */
    private fun assertRefused(vararg edits: ScrubEdit) {
        val source = ArraySource(input.copyOf())
        val sink = Buffer()
        val result = Scrubber.apply(plan(*edits), source, sink)
        assertIs<Outcome.Err>(result, "a plan of ${edits.map { it.start to it.end }} was applied")
        assertIs<VaultError.Unexpected>(result.error)
        assertEquals(0L, sink.size, "bytes were written for a refused plan")
        assertTrue(source.reads.isEmpty(), "the source was read for a refused plan")
    }

    @Test
    fun `overlapping edits are refused`() {
        assertRefused(edit(10, 20), edit(15, 25))
    }

    @Test
    fun `edits overlapping by a single byte are refused`() {
        assertRefused(edit(10, 20), edit(19, 25))
    }

    @Test
    fun `edits out of file order are refused`() {
        assertRefused(edit(50, 60), edit(10, 20))
    }

    @Test
    fun `an insertion inside an earlier edit's range is refused`() {
        assertRefused(edit(10, 20), edit(10, 10, 1))
    }

    @Test
    fun `an edit that ends before it starts is refused`() {
        assertRefused(edit(20, 10))
    }

    @Test
    fun `an edit before the start of the file is refused`() {
        assertRefused(edit(-1, 5))
    }

    @Test
    fun `an edit past the end of the file is refused`() {
        assertRefused(edit(990, 1001))
    }

    @Test
    fun `an insertion past the end of the file is refused`() {
        assertRefused(edit(1001, 1001, 1))
    }

    /**
     * A sink that checks each byte against what the output must be at that position and keeps none of them,
     * so a file larger than any array the test could hold can be verified as it streams.
     */
    private class CheckingSink(
        private val expectedAt: (Long) -> Byte,
    ) : RawSink {
        var written = 0L
            private set

        var firstMismatch: Long? = null
            private set

        override fun write(
            source: Buffer,
            byteCount: Long,
        ) {
            val block = source.readByteArray(byteCount.toInt())
            for (b in block) {
                if (firstMismatch == null && b != expectedAt(written)) firstMismatch = written
                written++
            }
        }

        override fun flush() = Unit

        override fun close() = Unit
    }

    @Test
    fun `a file far larger than the copy buffer streams through it without asking for more`() {
        val size = 64L * 1024 * 1024
        val source = GeneratedSource(size)
        // Drop one MiB from the middle: the output is the generated bytes with that range skipped.
        val dropStart = 20L * 1024 * 1024
        val dropEnd = dropStart + 1024 * 1024
        val sink = CheckingSink { p -> GeneratedSource.byteAt(if (p < dropStart) p else p + (dropEnd - dropStart)) }
        val result = Scrubber.apply(plan(ScrubEdit(dropStart, dropEnd, ByteArray(0))), source, sink)

        assertEquals(Outcome.Ok(Unit), result)
        assertEquals(null, sink.firstMismatch, "the output differs from the expected bytes at this position")
        assertEquals(size - (dropEnd - dropStart), sink.written)
        assertTrue(source.largestAsk <= Scrubber.COPY_BUFFER, "a read asked for ${source.largestAsk} bytes")
    }

    @Test
    fun `reads that return fewer bytes than asked are carried on from where they stopped`() {
        val source = GeneratedSource(10_000, maxPerRead = 7)
        val sink = Buffer()
        assertEquals(Outcome.Ok(Unit), Scrubber.apply(plan(edit(5000, 5003, 1, 2, 3)), source, sink))
        val expected =
            ByteArray(10_000) { GeneratedSource.byteAt(it.toLong()) }.let {
                it.copyOfRange(0, 5000) + bytes(1, 2, 3) + it.copyOfRange(5003, 10_000)
            }
        assertContentEquals(expected, sink.readByteArray())
    }

    @Test
    fun `a failed read is returned as the source reported it and nothing more is read`() {
        val stopped = VaultError.Io(IllegalStateException("the vault locked"))
        val source = ArraySource(patterned(300_000), failFrom = 200_000, failure = stopped)
        val result = Scrubber.apply(plan(edit(10, 20)), source, Buffer())

        assertEquals(Outcome.Err(stopped), result)
        assertSame(stopped, (result as Outcome.Err).error)
        assertEquals(1, source.reads.count { (position, _) -> position >= 200_000 }, "it read on after the failure")
    }

    @Test
    fun `a source that ends before its stated length is an error and not a shorter file`() {
        val result = Scrubber.apply(plan(), GeneratedSource(1000, endsEarlyAt = 600), Buffer())
        assertIs<Outcome.Err>(result)
        assertIs<VaultError.Io>(result.error)
    }

    @Test
    fun `a source that answers no bytes is an error rather than a wait for ever`() {
        val source = GeneratedSource(1000, answersZero = true)
        val result = Scrubber.apply(plan(), source, Buffer())
        assertIs<Outcome.Err>(result)
        assertEquals(1, source.readCount)
    }

    @Test
    fun `the sink is flushed once everything is written`() {
        var flushedAfter = -1L
        var written = 0L
        val sink =
            object : RawSink {
                override fun write(
                    source: Buffer,
                    byteCount: Long,
                ) {
                    source.skip(byteCount)
                    written += byteCount
                }

                override fun flush() {
                    flushedAfter = written
                }

                override fun close() = Unit
            }
        assertEquals(Outcome.Ok(Unit), Scrubber.apply(plan(edit(0, 10)), ArraySource(input.copyOf()), sink))
        assertEquals(990L, flushedAfter, "the sink was not flushed after the last byte")
    }

    @Test
    fun `the copy buffer holds none of the file once apply returns on success and on failure`() {
        // The file's bytes pass through the buffer; patterned bytes are mostly non-zero, so a buffer left as it
        // was is easy to see.
        val ok = ArraySource(input.copyOf())
        Scrubber.apply(plan(), ok, Buffer())
        val failed = ArraySource(patterned(200_000), failFrom = 100_000)
        Scrubber.apply(plan(), failed, Buffer())

        for (source in listOf(ok, failed)) {
            assertTrue(source.buffersFilled.isNotEmpty())
            source.buffersFilled.forEach { buffer -> assertTrue(buffer.all { it == 0.toByte() }, "a buffer kept data") }
        }
    }

    @Test
    fun `a sink that fails is an I-O error`() {
        val failing =
            object : RawSink {
                override fun write(
                    source: Buffer,
                    byteCount: Long,
                ): Unit = throw IOException("no space")

                override fun flush() = Unit

                override fun close() = Unit
            }
        val result = Scrubber.apply(plan(), ArraySource(input.copyOf()), failing)
        assertIs<Outcome.Err>(result)
        assertIs<VaultError.Io>(result.error)
    }
}
