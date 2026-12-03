package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [boxes]: the ISO base media box layout (ISO/IEC 14496-12 §4.2). The real tree comes from ffmpeg's `clip.mp4`;
 * the edge cases are built here from the standard's header rules, since no tool at hand writes them on demand.
 */
class BoxesTest {
    /** (type, start, header size, end) of each box, or the reason the walk refused. */
    private fun walk(
        bytes: ByteArray,
        start: Long = 0,
        end: Long = bytes.size.toLong(),
        depth: Int = 0,
        limits: ScrubLimits = ScrubLimits(),
    ): Outcome<Any> =
        reading(ArraySource(bytes), limits, onProblem = { it }) { reader ->
            reader.boxes(start, end, depth).map { listOf(it.type, it.start, it.headerSize, it.end) }
        }

    private fun header(
        size: Long,
        type: String,
    ): ByteArray = u32(size) + type.encodeToByteArray()

    private fun u32(value: Long): ByteArray = ByteArray(4) { ((value shr (24 - 8 * it)) and 0xFF).toByte() }

    private fun u64(value: Long): ByteArray = ByteArray(8) { ((value shr (56 - 8 * it)) and 0xFF).toByte() }

    @Test
    fun `the top level of an ffmpeg movie is read as it was written`() {
        // ffmpeg writes ftyp, free, mdat, then moov at the end; the sizes add up to the file's 2233 bytes.
        assertEquals(
            Outcome.Ok(
                listOf(
                    listOf("ftyp", 0L, 8, 32L),
                    listOf("free", 32L, 8, 40L),
                    listOf("mdat", 40L, 8, 1416L),
                    listOf("moov", 1416L, 8, 2233L),
                ),
            ),
            walk(Fixtures.bytes("clip.mp4")),
        )
    }

    @Test
    fun `the children of a box are read from its body`() {
        assertEquals(
            Outcome.Ok(
                listOf(
                    listOf("mvhd", 1424L, 8, 1532L),
                    listOf("trak", 1532L, 8, 2136L),
                    listOf("udta", 2136L, 8, 2233L),
                ),
            ),
            walk(Fixtures.bytes("clip.mp4"), start = 1424, end = 2233, depth = 1),
        )
    }

    @Test
    fun `a size of 1 means a 64-bit size follows the type`() {
        val bytes = header(1, "mdat") + u64(40) + ByteArray(24)
        assertEquals(Outcome.Ok(listOf(listOf("mdat", 0L, 16, 40L))), walk(bytes))
    }

    @Test
    fun `a size of 0 means the box runs to the end of its parent`() {
        val bytes = header(16, "free") + ByteArray(8) + header(0, "mdat") + ByteArray(100)
        assertEquals(
            Outcome.Ok(listOf(listOf("free", 0L, 8, 16L), listOf("mdat", 16L, 8, 124L))),
            walk(bytes),
        )
    }

    @Test
    fun `a uuid box carries its 16-byte extended type in the header`() {
        val bytes = header(40, "uuid") + ByteArray(16) { 0x11 } + ByteArray(16)
        assertEquals(Outcome.Ok(listOf(listOf("uuid", 0L, 24, 40L))), walk(bytes))
    }

    @Test
    fun `a box that reaches past the end of the file is malformed`() {
        // The real movie cut short: mdat says it is 1376 bytes long and the file ends inside it.
        assertEquals(Outcome.Ok(CouldNotCleanReason.Malformed), walk(Fixtures.bytes("clip.mp4").copyOf(1000)))
    }

    @Test
    fun `a box that reaches past the end of its parent is malformed`() {
        assertEquals(
            Outcome.Ok(CouldNotCleanReason.Malformed),
            walk(Fixtures.bytes("clip.mp4"), start = 1424, end = 2200, depth = 1),
        )
    }

    @Test
    fun `a box shorter than its own header is malformed`() {
        assertEquals(Outcome.Ok(CouldNotCleanReason.Malformed), walk(header(4, "free") + ByteArray(12)))
    }

    @Test
    fun `a 64-bit size shorter than its own header is malformed`() {
        assertEquals(Outcome.Ok(CouldNotCleanReason.Malformed), walk(header(1, "mdat") + u64(12) + ByteArray(8)))
    }

    @Test
    fun `bytes after the last box too few for a header are malformed`() {
        assertEquals(Outcome.Ok(CouldNotCleanReason.Malformed), walk(header(8, "free") + ByteArray(3)))
    }

    @Test
    fun `nesting deeper than the limit is refused`() {
        val bytes = header(8, "free")
        assertEquals(Outcome.Ok(listOf(listOf("free", 0L, 8, 8L))), walk(bytes, depth = 16))
        assertEquals(Outcome.Ok(CouldNotCleanReason.LimitExceeded), walk(bytes, depth = 17))
    }

    @Test
    fun `more boxes than the limit are refused`() {
        val ten = (1..10).fold(ByteArray(0)) { acc, _ -> acc + header(8, "free") }
        assertEquals(
            10,
            (walk(ten, limits = ScrubLimits(maxBoxes = 10)) as Outcome.Ok).value.let { (it as List<*>).size },
        )
        assertEquals(
            Outcome.Ok(CouldNotCleanReason.LimitExceeded),
            walk(ten + header(8, "free"), limits = ScrubLimits(maxBoxes = 10)),
        )
    }

    @Test
    fun `a read the source refuses is returned as the source's own error`() {
        val stopped = VaultError.Io(IllegalStateException("the vault locked"))
        val result =
            reading(
                ArraySource(Fixtures.bytes("clip.mp4"), failFrom = 1000, failure = stopped),
                ScrubLimits(),
                { it },
            ) {
                it.boxes(0, 2233, 0)
            }
        assertEquals(Outcome.Err(stopped), result)
    }
}
