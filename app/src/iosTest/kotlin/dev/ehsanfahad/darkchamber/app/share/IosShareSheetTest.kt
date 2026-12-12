package dev.ehsanfahad.darkchamber.app.share

import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The iOS share sheet's decisions: what its close answers, and that it offers no time to keep copies — they go as it
 * closes. Presenting the sheet needs a window, which the test process has not got; it is on the iPhone list.
 */
class IosShareSheetTest {
    @Test
    fun a_completed_sheet_is_a_pick() {
        assertEquals(Handoff.Picked, sheetAnswer(completed = true))
    }

    @Test
    fun a_sheet_closed_without_completing_is_not() {
        assertEquals(Handoff.NotPicked, sheetAnswer(completed = false))
    }

    @Test
    fun the_sheet_offers_no_time_to_keep_copies() {
        assertFalse(IosShareSheet { null }.offersKeepChoice)
    }
}
