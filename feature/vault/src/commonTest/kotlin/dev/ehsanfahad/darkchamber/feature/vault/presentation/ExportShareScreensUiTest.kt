package dev.ehsanfahad.darkchamber.feature.vault.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.model.VaultItemKind
import dev.ehsanfahad.darkchamber.core.testing.UiTest
import dev.ehsanfahad.darkchamber.core.testing.assertNoText
import dev.ehsanfahad.darkchamber.core.testing.onButton
import dev.ehsanfahad.darkchamber.core.testing.setThemedContent
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItem
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItemMeta
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareKeep
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultExport
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerPage
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * The export dialog with Share and Open in…: the buttons stacked in their order and wired to their intents, the time
 * choice where the platform keeps the copies that long, the share's notes, and the no-room line.
 */
class ExportShareScreensUiTest : UiTest() {
    /** An export whose state the test sets, recording every intent by name. */
    private class RecordingExport(
        start: ExportState,
    ) : VaultExport {
        val calls = mutableListOf<String>()
        override val state: Value<ExportState> = MutableValue(start)

        override fun setRemoveDetails(on: Boolean) {
            calls += "removeDetails=$on"
        }

        override fun setExportUncleanable(on: Boolean) {
            calls += "exportUncleanable=$on"
        }

        override fun saveTo() {
            calls += "saveTo"
        }

        override fun share() {
            calls += "share"
        }

        override fun openIn() {
            calls += "openIn"
        }

        override fun setKeep(keep: Duration) {
            calls += "keep=$keep"
        }

        override fun cancel() {
            calls += "cancel"
        }

        override fun requestStop() {
            calls += "requestStop"
        }

        override fun keepExporting() {
            calls += "keepExporting"
        }

        override fun confirmStop() {
            calls += "confirmStop"
        }

        override fun dismiss() {
            calls += "dismiss"
        }
    }

    /** One file, checked, with a hand-off and the time chosen on this platform. */
    private val oneFile =
        ExportState.Asking(
            files = 1,
            onlyName = "ledger.docx",
            checking = false,
            checked = 1,
            found = emptySet(),
            notCleaned = 1,
            couldNotClean = 0,
            unverified = 0,
            unreadable = 0,
            removeDetails = true,
            exportUncleanable = false,
            toExport = 1,
            handsOff = true,
            keepChoice = true,
        )

    private fun label(action: ExportAction) =
        when (action) {
            ExportAction.OpenIn -> ExportFormat.openIn()
            ExportAction.Share -> ExportFormat.share()
            ExportAction.SaveTo -> ExportFormat.saveTo()
            ExportAction.Cancel -> ExportFormat.cancel()
        }

    /** Each action is a button wired to its own intent. */
    @Test
    fun each_action_is_a_button_that_asks_for_itself() =
        runComposeUiTest {
            val export = RecordingExport(oneFile)
            setThemedContent { ExportScreens(export) }

            // The buttons sit below what scrolls: always on screen.
            onButton(ExportFormat.share().resolve()).performClick()
            onButton(ExportFormat.openIn().resolve()).performClick()
            onButton(ExportFormat.saveTo().resolve()).performClick()
            onButton(ExportFormat.cancel().resolve()).performClick()

            assertEquals(listOf("share", "openIn", "saveTo", "cancel"), export.calls)
        }

    /** The buttons stand one above the next in the decided order — whichever leads. */
    @Test
    fun the_buttons_stack_in_their_order() =
        runComposeUiTest {
            var shown by mutableStateOf(oneFile)
            setThemedContent { ExportScreens(RecordingExport(shown)) }
            for (asking in listOf(oneFile, oneFile.copy(openInFirst = true))) {
                shown = asking
                waitForIdle()

                val tops = asking.actions().map { onButton(label(it).resolve()).getBoundsInRoot().top }
                assertEquals(tops.sorted(), tops, "for ${asking.actions()}")
                assertTrue(tops.zipWithNext().all { (a, b) -> a < b }, "one per line: $tops")
            }
        }

    /** Several files: no Open in…. */
    @Test
    fun several_files_offer_no_open_in() =
        runComposeUiTest {
            setThemedContent { ExportScreens(RecordingExport(oneFile.copy(files = 2, onlyName = null, toExport = 2))) }

            onButton(ExportFormat.share().resolve()).assertIsDisplayed()
            onButton(ExportFormat.openIn().resolve()).assertDoesNotExist()
        }

    /** While the files are checked nothing can leave: Share and Open in… wait with Save to…; Cancel does not. */
    @Test
    fun the_hand_offs_wait_for_the_check() =
        runComposeUiTest {
            setThemedContent { ExportScreens(RecordingExport(oneFile.copy(checking = true, toExport = 0))) }

            onButton(ExportFormat.share().resolve()).assertIsNotEnabled()
            onButton(ExportFormat.openIn().resolve()).assertIsNotEnabled()
            onButton(ExportFormat.cancel().resolve()).assertIsEnabled()
        }

    /** The time choice: the four times, the chosen one selected, a tap choosing another. */
    @Test
    fun the_time_choice_shows_the_times_and_chooses_one() =
        runComposeUiTest {
            val export = RecordingExport(oneFile.copy(keep = 15.minutes))
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.keepHeading().resolve()).performScrollTo().assertIsDisplayed()
            for (keep in ShareKeep.choices) {
                val option = onNodeWithText(ExportFormat.keepOption(keep).resolve()).performScrollTo()
                if (keep == 15.minutes) option.assertIsSelected() else option.assertIsNotSelected()
            }
            onNodeWithText(ExportFormat.keepOption(30.minutes).resolve()).performClick()

            assertEquals(listOf("keep=30m"), export.calls)
        }

    /** Where the platform decides how long the copies last, there is no choice to show. */
    @Test
    fun no_time_choice_where_the_platform_decides() =
        runComposeUiTest {
            setThemedContent { ExportScreens(RecordingExport(oneFile.copy(keepChoice = false))) }

            assertNoText(ExportFormat.keepHeading().resolve())
            assertNoText(ExportFormat.keepOption(ShareKeep.default).resolve())
        }

    @Test
    fun the_share_notes_are_shown() =
        runComposeUiTest {
            setThemedContent { ExportScreens(RecordingExport(oneFile)) }

            for (note in ExportFormat.shareNotes(oneFile)) {
                onNodeWithText(note.resolve()).performScrollTo().assertIsDisplayed()
            }
        }

    /** With an earlier share's copies kept, the line about them is drawn among the notes. */
    @Test
    fun the_earlier_copies_line_is_shown() =
        runComposeUiTest {
            val keptBefore = oneFile.copy(earlierKept = true)
            setThemedContent { ExportScreens(RecordingExport(keptBefore)) }

            onNodeWithText(ExportFormat.earlierKept().resolve()).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun not_enough_room_is_shown_only_when_so() =
        runComposeUiTest {
            val noRoom = ExportFormat.noRoom(oneFile.copy(noRoom = true))!!.resolve()
            setThemedContent { ExportScreens(RecordingExport(oneFile)) }
            assertNoText(noRoom)
        }

    @Test
    fun not_enough_room_is_shown_when_so() =
        runComposeUiTest {
            val asking = oneFile.copy(noRoom = true)
            setThemedContent { ExportScreens(RecordingExport(asking)) }

            onNodeWithText(ExportFormat.noRoom(asking)!!.resolve()).performScrollTo().assertIsDisplayed()
        }

    // The viewer's page for a file it cannot show.

    private val item =
        GalleryItem(
            id = byteArrayOf(1),
            kind = VaultItemKind.FILE,
            size = 10,
            createdAt = 0,
            meta = GalleryItemMeta.Readable("ledger.docx", "application/octet-stream"),
        )

    private fun viewing(page: ViewerPage) =
        ViewerState(items = listOf(item), index = 0, pages = mapOf(item.id.toListKey() to page), loading = false)

    private val notViewable = ViewerPage.NotViewable(badge = Copy.Verbatim("DOCX"))

    /** Only the page for a kind the viewer has no viewer for offers Open in…: nothing else says "open it elsewhere". */
    @Test
    fun only_the_not_viewable_page_offers_open_in() {
        assertTrue(ViewerFormat.offersOpenIn(notViewable))
        val others =
            listOf(
                ViewerPage.Loading,
                ViewerPage.NotText,
                ViewerPage.TooLarge,
                ViewerPage.CantShow,
                ViewerPage.CantPlay,
                ViewerPage.Unreadable,
                ViewerPage.Unverified,
                ViewerPage.NeedsUpdate,
                ViewerPage.CouldntOpen,
            )
        for (page in others) assertFalse(ViewerFormat.offersOpenIn(page), "$page")
    }

    @Test
    fun the_not_viewable_page_opens_the_file_in_another_app_where_one_can() =
        runComposeUiTest {
            var asked = 0
            var offered by mutableStateOf(true)
            setThemedContent {
                TestViewerScreen(state = viewing(notViewable), onRequestOpenIn = if (offered) ({ asked++ }) else null)
            }

            onButton(ExportFormat.openIn().resolve()).performClick()
            assertEquals(1, asked)

            offered = false
            onButton(ExportFormat.openIn().resolve()).assertDoesNotExist()
        }

    /** A page with something of its own to say — a file too large, one that failed its check — offers no Open in…. */
    @Test
    fun other_pages_offer_no_open_in() =
        runComposeUiTest {
            setThemedContent { TestViewerScreen(state = viewing(ViewerPage.Unverified), onRequestOpenIn = {}) }

            onButton(ExportFormat.openIn().resolve()).assertDoesNotExist()
        }

    /** Without a hand-off the dialog is Save to…'s: no Share, no time, no share notes. */
    @Test
    fun without_a_hand_off_nothing_of_a_share_is_drawn() =
        runComposeUiTest {
            setThemedContent { ExportScreens(RecordingExport(oneFile.copy(handsOff = false))) }

            onButton(ExportFormat.share().resolve()).assertDoesNotExist()
            onButton(ExportFormat.openIn().resolve()).assertDoesNotExist()
            assertNoText(ExportFormat.keepHeading().resolve())
            assertNoText(ExportFormat.shareNotes(oneFile).first().resolve())
        }
}
