package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What [Scrubber.plan] answers for a file it does not clean, and for one whose structure recognition already finds
 * damaged — the two answers export shows besides a plan.
 */
class ScrubberPlanTest {
    @Test
    fun `a file of a format the scrubber does not clean is not cleaned`() {
        assertEquals(Outcome.Ok(ScrubAnswer.NotCleaned), planOf("Just some text".encodeToByteArray()))
        assertEquals(Outcome.Ok(ScrubAnswer.NotCleaned), planOf(Fixtures.bytes("photo.avif")))
    }

    @Test
    fun `a movie damaged at the top level could not be cleaned`() {
        // clip.mp4's moov (1416–2233) cut short: its size now runs past the file.
        val cut = Fixtures.bytes("clip.mp4").copyOf(2232)
        assertEquals(Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.Malformed)), planOf(cut))
    }
}
