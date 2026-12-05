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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** [Scrubber.applying]: a plan applied to a file pushed through it, however the pushes are cut. */
class ScrubbingSinkTest {
    private val input = patterned(1000)

    private fun slice(
        from: Int,
        to: Int,
    ): ByteArray = input.copyOfRange(from, to)

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    /** Each plan, with the output it must give — the same answers [Scrubber.apply] gives. */
    private val cases: List<Pair<List<ScrubEdit>, ByteArray>> =
        listOf(
            emptyList<ScrubEdit>() to input,
            listOf(edit(0, 100)) to slice(100, 1000),
            listOf(edit(300, 450)) to slice(0, 300) + slice(450, 1000),
            listOf(edit(900, 1000)) to slice(0, 900),
            listOf(edit(10, 13, 0xAA, 0xBB, 0xCC)) to slice(0, 10) + bytes(0xAA, 0xBB, 0xCC) + slice(13, 1000),
            listOf(edit(2, 2, 7, 8)) to slice(0, 2) + bytes(7, 8) + slice(2, 1000),
            listOf(edit(1000, 1000, 9)) to input + bytes(9),
            listOf(
                edit(0, 0, 1),
                edit(0, 5),
                edit(5, 8, 2, 2),
                edit(8, 8, 3),
                edit(20, 30),
                edit(999, 1000, 4),
            ) to bytes(1) + bytes(2, 2) + bytes(3) + slice(8, 20) + slice(30, 999) + bytes(4),
            listOf(edit(0, 1000)) to ByteArray(0),
        )

    /** [input] pushed through [edits] in writes of [pieceSize] bytes; the output once finished. */
    private fun pushed(
        edits: List<ScrubEdit>,
        pieceSize: Int,
    ): ByteArray {
        val out = Buffer()
        val scrubbing = assertIs<Outcome.Ok<ScrubbingSink>>(Scrubber.applying(plan(*edits.toTypedArray()), 1000, out))
        var position = 0
        while (position < input.size) {
            val end = minOf(position + pieceSize, input.size)
            val piece = Buffer().apply { write(input, position, end) }
            scrubbing.value.write(piece, piece.size)
            assertEquals(0L, piece.size, "a write left bytes in the buffer it was given")
            position = end
        }
        assertEquals(Outcome.Ok(Unit), scrubbing.value.finish())
        return out.readByteArray()
    }

    @Test
    fun `every plan gives the same file whether it arrives a byte at a time or whole`() {
        for ((index, case) in cases.withIndex()) {
            val (edits, expected) = case
            for (pieceSize in listOf(1, 2, 3, 7, 64, 333, 999, 1000)) {
                assertContentEquals(expected, pushed(edits, pieceSize), "plan $index in writes of $pieceSize bytes")
            }
        }
    }

    @Test
    fun `a plan that cannot be right is refused before anything is written`() {
        val refused =
            listOf(
                listOf(edit(10, 20), edit(19, 25)),
                listOf(edit(50, 60), edit(10, 20)),
                listOf(edit(20, 10)),
                listOf(edit(-1, 5)),
                listOf(edit(990, 1001)),
                listOf(edit(1001, 1001, 1)),
            )
        for (edits in refused) {
            val out = Buffer()
            val result = Scrubber.applying(plan(*edits.toTypedArray()), 1000, out)
            assertIs<Outcome.Err>(result, "a plan of ${edits.map { it.start to it.end }} was accepted")
            assertIs<VaultError.Unexpected>(result.error)
            assertEquals(0L, out.size)
        }
    }

    @Test
    fun `more bytes than the file's length are refused and none of them is written`() {
        val out = Buffer()
        val scrubbing = (Scrubber.applying(plan(), 10, out) as Outcome.Ok).value
        scrubbing.write(Buffer().apply { write(input, 0, 10) }, 10)
        assertFailsWith<IOException> {
            scrubbing.write(Buffer().apply { write(input, 10, 11) }, 1)
        }
        assertEquals(10L, out.size)
    }

    @Test
    fun `a file that ends before its length is an error when finished`() {
        val scrubbing = (Scrubber.applying(plan(), 1000, Buffer()) as Outcome.Ok).value
        scrubbing.write(Buffer().apply { write(input, 0, 600) }, 600)
        val result = scrubbing.finish()
        assertIs<Outcome.Err>(result)
        assertIs<VaultError.Io>(result.error)
    }

    @Test
    fun `an insertion at the very end is written only when the file is finished`() {
        val out = Buffer()
        val scrubbing = (Scrubber.applying(plan(edit(1000, 1000, 9)), 1000, out) as Outcome.Ok).value
        scrubbing.write(Buffer().apply { write(input) }, 1000)
        assertEquals(1000L, out.size, "the insertion came before the file was finished")
        assertEquals(Outcome.Ok(Unit), scrubbing.finish())
        assertContentEquals(input + bytes(9), out.readByteArray())
    }

    /** A sink that records flushes, closes and how much reached it by the last flush. */
    private class RecordingSink : RawSink {
        var written = 0L
        var flushedAt = -1L
        var closed = false

        override fun write(
            source: Buffer,
            byteCount: Long,
        ) {
            source.skip(byteCount)
            written += byteCount
        }

        override fun flush() {
            flushedAt = written
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun `a flush reaches the sink behind it`() {
        val behind = RecordingSink()
        val scrubbing = (Scrubber.applying(plan(), 1000, behind) as Outcome.Ok).value
        scrubbing.write(Buffer().apply { write(input, 0, 400) }, 400)
        scrubbing.flush()
        assertEquals(400L, behind.flushedAt)
    }

    @Test
    fun `finishing flushes everything to the sink behind it and never closes it`() {
        val behind = RecordingSink()
        val scrubbing = (Scrubber.applying(plan(edit(1000, 1000, 9)), 1000, behind) as Outcome.Ok).value
        scrubbing.write(Buffer().apply { write(input) }, 1000)
        scrubbing.finish()
        assertEquals(1001L, behind.flushedAt)
        scrubbing.close()
        assertFalse(behind.closed, "the caller's sink was closed")
    }

    @Test
    fun `a sink behind that fails reaches the writer as its own exception`() {
        val failing =
            object : RawSink {
                override fun write(
                    source: Buffer,
                    byteCount: Long,
                ): Unit = throw IOException("no space")

                override fun flush() = Unit

                override fun close() = Unit
            }
        val scrubbing = (Scrubber.applying(plan(), 1000, failing) as Outcome.Ok).value
        val thrown = assertFailsWith<IOException> { scrubbing.write(Buffer().apply { write(input) }, 1000) }
        assertTrue(thrown.message == "no space")
    }
}
