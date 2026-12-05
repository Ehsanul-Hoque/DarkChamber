package dev.ehsanfahad.darkchamber.app.export

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNull

/**
 * The part of the iOS export picker a test can reach: presenting the folder picker needs an app's
 * window, so the picker itself and the security-scoped folder are checked on an iPhone.
 */
class IosExportPickerTest {
    /** Nothing to export has nowhere to go: no picker is presented, and no window is even asked for. */
    @Test
    fun nothing_to_export_asks_nothing() =
        runTest {
            var asked = false
            val picker =
                IosExportPicker {
                    asked = true
                    null
                }

            assertNull(picker.pickDestination(emptyList()))
            assertNull(if (asked) "asked" else null, "no window was asked for")
        }
}
