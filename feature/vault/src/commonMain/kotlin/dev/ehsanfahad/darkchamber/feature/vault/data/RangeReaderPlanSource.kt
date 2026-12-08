package dev.ehsanfahad.darkchamber.feature.vault.data

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.scrub.ScrubSource
import dev.ehsanfahad.darkchamber.core.vault.RangeReader
import dev.ehsanfahad.darkchamber.feature.vault.domain.PlanSource

/**
 * A vault item's range reader as the scrubber's source. The reader already stops on a lock; [stillWanted]
 * adds the caller's own stop (a cancelled planning job), asked before every read, answered as the same
 * [VaultError.Stopped] a lock gives. The reader's end is mapped to the source's by name, though the two
 * constants are equal today.
 */
internal class RangeReaderPlanSource(
    private val reader: RangeReader,
    private val stillWanted: () -> Boolean,
) : PlanSource {
    override val length: Long get() = reader.length

    override fun readAt(
        position: Long,
        into: ByteArray,
        offset: Int,
        size: Int,
    ): Outcome<Int> {
        if (!stillWanted()) return Outcome.Err(VaultError.Stopped)
        return when (val read = reader.readAt(position, into, offset, size)) {
            is Outcome.Ok -> if (read.value == RangeReader.END) Outcome.Ok(ScrubSource.END) else read
            is Outcome.Err -> read
        }
    }

    override fun close() = reader.close()
}
