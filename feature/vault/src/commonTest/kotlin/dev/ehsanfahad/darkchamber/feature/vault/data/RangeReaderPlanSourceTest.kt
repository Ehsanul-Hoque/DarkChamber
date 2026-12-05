package dev.ehsanfahad.darkchamber.feature.vault.data

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.scrub.ScrubSource
import dev.ehsanfahad.darkchamber.feature.vault.BytesRangeReader
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** A vault item's range reader as the scrubber's source: the same bytes, and a stop the caller can ask for. */
class RangeReaderPlanSourceTest {
    private val bytes = byteArrayOf(10, 20, 30, 40)

    @Test
    fun it_reads_what_the_reader_reads() {
        val source = RangeReaderPlanSource(BytesRangeReader(bytes)) { true }
        val into = ByteArray(3)

        assertEquals(4L, source.length)
        assertEquals(Outcome.Ok(3), source.readAt(1, into, 0, 3))
        assertContentEquals(byteArrayOf(20, 30, 40), into)
    }

    /** The reader's end is the source's end, by name — the two constants only happen to be equal. */
    @Test
    fun the_end_of_the_item_is_the_end_of_the_source() {
        val source = RangeReaderPlanSource(BytesRangeReader(bytes)) { true }

        assertEquals(Outcome.Ok(ScrubSource.END), source.readAt(4, ByteArray(1), 0, 1))
    }

    /** Once the caller no longer wants the plan, a read is refused as a stop and the reader is not touched. */
    @Test
    fun a_read_after_the_caller_stopped_wanting_it_is_a_stop() {
        val reader = BytesRangeReader(bytes)
        val source = RangeReaderPlanSource(reader) { false }

        assertEquals(Outcome.Err(VaultError.Stopped), source.readAt(0, ByteArray(1), 0, 1))
        assertEquals(0, reader.reads)
    }

    @Test
    fun closing_the_source_closes_the_reader() {
        val reader = BytesRangeReader(bytes)

        RangeReaderPlanSource(reader) { true }.close()

        assertEquals(1, reader.closes)
    }
}
