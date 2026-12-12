package dev.ehsanfahad.darkchamber.feature.vault.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasProgressBarRangeInfo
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
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDetail
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItem
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItemMeta
import dev.ehsanfahad.darkchamber.feature.vault.api.GallerySelection
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryState
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareKind
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultExport
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerPage
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration

/**
 * The export on screen: the dialog's switch, Found list, choice and Save to…, the writing's Stop and its question,
 * the result's Done — each wired to its intent — and Export in the viewer's bar.
 */
class ExportScreensUiTest : UiTest() {
    /** An export whose state the test sets, recording every intent by name. */
    private class RecordingExport(
        start: ExportState,
    ) : VaultExport {
        val calls = mutableListOf<String>()
        val mutable = MutableValue(start)
        override val state: Value<ExportState> = mutable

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

    private val checked =
        ExportState.Asking(
            files = 3,
            onlyName = null,
            checking = false,
            checked = 3,
            found = setOf(ExportDetail.Location, ExportDetail.DateTaken),
            notCleaned = 0,
            couldNotClean = 2,
            unverified = 0,
            unreadable = 0,
            removeDetails = true,
            exportUncleanable = false,
            toExport = 1,
        )

    @Test
    fun while_checking_the_dialog_says_how_far_and_save_to_waits() =
        runComposeUiTest {
            val export = RecordingExport(checked.copy(checking = true, checked = 1, found = emptySet()))
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.checking(1, 3).resolve()).assertIsDisplayed()
            onButton(ExportFormat.saveTo().resolve()).assertIsNotEnabled()
        }

    @Test
    fun once_checked_the_dialog_lists_what_was_found_and_save_to_saves() =
        runComposeUiTest {
            val export = RecordingExport(checked)
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.title(3, null).resolve()).assertIsDisplayed()
            onNodeWithText(ExportFormat.category(ExportDetail.Location).resolve()).assertIsDisplayed()
            onNodeWithText(ExportFormat.category(ExportDetail.DateTaken).resolve()).assertIsDisplayed()
            assertNoText(ExportFormat.category(ExportDetail.Software).resolve())
            onNodeWithText(ExportFormat.leavesVault().resolve()).performScrollTo().assertIsDisplayed()

            onButton(ExportFormat.saveTo().resolve()).assertIsEnabled().performClick()
            assertEquals(listOf("saveTo"), export.calls)
        }

    @Test
    fun a_checked_file_that_held_nothing_says_so() =
        runComposeUiTest {
            val export = RecordingExport(checked.copy(found = emptySet(), cleanable = 1))
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.nothingFound().resolve()).assertIsDisplayed()
        }

    @Test
    fun files_nobody_could_check_are_not_said_to_hold_nothing() =
        runComposeUiTest {
            val export = RecordingExport(checked.copy(files = 2, checked = 2, found = emptySet(), toExport = 0))
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.couldNotClean(2, files = 2)!!.resolve()).assertIsDisplayed()
            assertNoText(ExportFormat.nothingFound().resolve())
            assertNoText(ExportFormat.found().resolve())
        }

    @Test
    fun the_switch_turns_the_cleaning_off_and_with_it_off_the_details_go_with_the_export() =
        runComposeUiTest {
            val export = RecordingExport(checked)
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.removeDetails().resolve()).assertIsOn().performClick()
            assertEquals(listOf("removeDetails=false"), export.calls)

            export.mutable.value = checked.copy(removeDetails = false)
            onNodeWithText(ExportFormat.removeDetails().resolve()).assertIsOff()
            onNodeWithText(ExportFormat.detailsKept().resolve()).assertIsDisplayed()
            assertNoText(ExportFormat.category(ExportDetail.Location).resolve())
            assertNoText(ExportFormat.skipUncleanable(2).resolve())
        }

    @Test
    fun the_files_that_could_not_be_cleaned_are_skipped_unless_the_user_chooses_otherwise() =
        runComposeUiTest {
            val export = RecordingExport(checked)
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.couldNotClean(2, files = 3)!!.resolve()).assertIsDisplayed()
            onNodeWithText(ExportFormat.skipUncleanable(2).resolve()).assertIsSelected()
            onNodeWithText(ExportFormat.exportUncleanable(2).resolve()).performClick()

            assertEquals(listOf("exportUncleanable=true"), export.calls)
        }

    @Test
    fun cancel_closes_the_dialog() =
        runComposeUiTest {
            val export = RecordingExport(checked)
            setThemedContent { ExportScreens(export) }

            onButton(ExportFormat.cancel().resolve()).performClick()

            assertEquals(listOf("cancel"), export.calls)
        }

    @Test
    fun the_writing_says_which_file_and_stop_asks_before_stopping() =
        runComposeUiTest {
            val writing = ExportState.Writing(file = 2, files = 3, written = 10, total = 100)
            val export = RecordingExport(writing)
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.exporting(writing).resolve()).assertIsDisplayed()
            onNodeWithText(ExportFormat.keepOpen(writing).resolve()).assertIsDisplayed()
            // 10 of 100 bytes read: the bar a tenth full.
            onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.1f, 0f..1f))).assertIsDisplayed()
            assertNoText(ExportFormat.stopExplanation(writing).resolve())
            onButton(ExportFormat.stop().resolve()).performClick()
            assertEquals(listOf("requestStop"), export.calls)

            export.mutable.value = writing.copy(askingToStop = true)
            onNodeWithText(ExportFormat.stopExplanation(writing).resolve()).assertIsDisplayed()
            onButton(ExportFormat.keepExporting(writing).resolve()).performClick()
            onButton(ExportFormat.stopConfirm(writing).resolve()).performClick()
            assertEquals(listOf("requestStop", "keepExporting", "confirmStop"), export.calls)

            export.mutable.value = writing.copy(stopping = true)
            onNodeWithText(ExportFormat.stopping().resolve()).assertIsDisplayed()
            onButton(ExportFormat.stop().resolve()).assertDoesNotExist()
        }

    /** A share's copies being written, and its stop question, are told as a share's — the state reaches the lines. */
    @Test
    fun a_share_being_prepared_is_told_as_a_share() =
        runComposeUiTest {
            val writing = ExportState.Writing(file = 1, files = 2, written = 0, total = 100, handOff = ShareKind.Share)
            val export = RecordingExport(writing.copy(askingToStop = true))
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.exporting(writing).resolve()).assertIsDisplayed()
            onNodeWithText(ExportFormat.stopQuestion(writing).resolve()).assertIsDisplayed()
            onButton(ExportFormat.keepExporting(writing).resolve()).assertIsDisplayed()
            assertNoText(ExportFormat.stopQuestion(writing.copy(handOff = null)).resolve())
        }

    @Test
    fun the_result_says_what_came_of_it_and_done_closes_it() =
        runComposeUiTest {
            val done = ExportState.Done(2, 1, 0, 0, 0, 0)
            val export = RecordingExport(done)
            setThemedContent { ExportScreens(export) }

            onNodeWithText(ExportFormat.resultTitle(done).resolve()).assertIsDisplayed()
            for (line in ExportFormat.resultLines(done)) onNodeWithText(line.resolve()).assertIsDisplayed()
            onButton(ExportFormat.done().resolve()).performClick()

            assertEquals(listOf("dismiss"), export.calls)
        }

    @Test
    fun nothing_is_drawn_while_closed_or_while_the_picker_is_up() =
        runComposeUiTest {
            val export = RecordingExport(checked)
            setThemedContent { ExportScreens(export) }
            onButton(ExportFormat.saveTo().resolve()).assertIsDisplayed()

            for (state in listOf(ExportState.Closed, ExportState.Picking)) {
                export.mutable.value = state
                assertNoText(ExportFormat.saveTo().resolve())
                assertNoText(ExportFormat.title(3, null).resolve())
            }
        }

    // The entry points.

    private val item =
        GalleryItem(
            id = byteArrayOf(1),
            kind = VaultItemKind.FILE,
            size = 10,
            createdAt = 0,
            meta = GalleryItemMeta.Readable("ledger.xyz", "application/octet-stream"),
        )

    private val viewing =
        ViewerState(
            items = listOf(item),
            index = 0,
            pages = mapOf(item.id.toListKey() to ViewerPage.NotViewable(badge = Copy.Verbatim("XYZ"))),
            loading = false,
        )

    @Test
    fun the_viewers_bar_offers_export_only_where_there_is_somewhere_to_export_to() =
        runComposeUiTest {
            var asked = 0
            var offered by mutableStateOf(true)
            setThemedContent {
                TestViewerScreen(state = viewing, onRequestExport = if (offered) ({ asked++ }) else null)
            }

            onButton(ExportFormat.exportAction().resolve()).performClick()
            assertEquals(1, asked)

            offered = false
            onButton(ExportFormat.exportAction().resolve()).assertDoesNotExist()
        }

    @Test
    fun the_selection_bar_offers_export_only_where_there_is_somewhere_to_export_to_and_only_for_a_selection() =
        runComposeUiTest {
            var asked = 0
            var offered by mutableStateOf(true)
            var selected by mutableStateOf(listOf(item.id))
            setThemedContent {
                TestGalleryScreen(
                    state =
                        GalleryState(
                            items = listOf(item),
                            loading = false,
                            selection = GallerySelection(active = true, ids = selected),
                        ),
                    onExportSelection = if (offered) ({ asked++ }) else null,
                )
            }

            onButton(ExportFormat.exportAction().resolve()).performClick()
            assertEquals(1, asked)

            selected = emptyList()
            onButton(ExportFormat.exportAction().resolve()).assertIsNotEnabled()

            offered = false
            onButton(ExportFormat.exportAction().resolve()).assertDoesNotExist()
        }
}
