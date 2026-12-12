package dev.ehsanfahad.darkchamber.feature.vault.presentation

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import dev.ehsanfahad.darkchamber.core.model.ItemFilter
import dev.ehsanfahad.darkchamber.core.model.NotSavedReporter
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.feature.vault.FakeExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.FakeShareHandoff
import dev.ehsanfahad.darkchamber.feature.vault.FakeVaultItems
import dev.ehsanfahad.darkchamber.feature.vault.IdleVaultImports
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItem
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerPage
import dev.ehsanfahad.darkchamber.feature.vault.domain.CreateAlbum
import dev.ehsanfahad.darkchamber.feature.vault.domain.DeleteAlbum
import dev.ehsanfahad.darkchamber.feature.vault.domain.FileItems
import dev.ehsanfahad.darkchamber.feature.vault.domain.GalleryControls
import dev.ehsanfahad.darkchamber.feature.vault.domain.ObserveAlbum
import dev.ehsanfahad.darkchamber.feature.vault.domain.ObserveAlbums
import dev.ehsanfahad.darkchamber.feature.vault.domain.ObserveGallery
import dev.ehsanfahad.darkchamber.feature.vault.domain.PlanExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.RenameAlbum
import dev.ehsanfahad.darkchamber.feature.vault.domain.WriteExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.WriteShare
import dev.ehsanfahad.darkchamber.feature.vault.readableMeta
import dev.ehsanfahad.darkchamber.feature.vault.summary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration

/**
 * Where an export starts: the viewer's item shown, and the gallery's selection — each opening the export's dialog
 * on exactly those files, by name, with any whose name would not open counted and never named.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExportEntryTest {
    private val lifecycle = LifecycleRegistry().apply { resume() }
    private val back = BackDispatcher()

    private val items =
        FakeVaultItems().apply {
            summaries.value =
                listOf(
                    summary(byteArrayOf(1), readableMeta("one.jpg", "image/jpeg"), size = 30),
                    summary(byteArrayOf(2), Outcome.Err(VaultError.Crypto.IntegrityFailure), size = 40),
                    summary(byteArrayOf(3), readableMeta("three.png", "image/png"), size = 50),
                )
        }

    /** The checks wait on a dispatcher nothing advances: each test reads the dialog as it opens. */
    private fun TestScope.tools(sharing: Boolean = false): ExportTools {
        val held = StandardTestDispatcher(testScheduler)
        val reporter = NotSavedReporter { _, _, _ -> }
        val shareTools = ShareTools(FakeShareHandoff(), WriteShare(items, reporter, held), lockVault = {})
        return ExportTools(
            plan = PlanExport(openSource = { _, _ -> Outcome.Err(VaultError.Stopped) }, ioContext = held),
            write = WriteExport(items, reporter, held),
            picker = FakeExportPicker(),
            sharing = shareTools.takeIf { sharing },
        )
    }

    private fun TestScope.viewer(
        startId: ByteArray,
        tools: ExportTools? = tools(),
    ) = ViewerComponent(
        componentContext = DefaultComponentContext(lifecycle, backHandler = back),
        observeGallery = ObserveGallery(items),
        observeAlbum = ObserveAlbum(items),
        load = { _: GalleryItem, _: Int -> LoadedPage.Page(ViewerPage.CantShow) },
        shred = { Outcome.Ok(Unit) },
        filter = ItemFilter.All,
        controls = GalleryControls(),
        startId = startId,
        onBack = {},
        openRange = items::openRange,
        playerFactory = null,
        mainContext = UnconfinedTestDispatcher(testScheduler),
        ioContext = UnconfinedTestDispatcher(testScheduler),
        releaseContext = UnconfinedTestDispatcher(testScheduler),
        exportTools = tools,
    ).also { it.viewportMeasured(1_000, 2_000) }

    private fun TestScope.gallery(tools: ExportTools? = tools()): DefaultVaultGalleryComponent {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return DefaultVaultGalleryComponent(
            componentContext = DefaultComponentContext(lifecycle, backHandler = back),
            observeGallery = ObserveGallery(items),
            imports = IdleVaultImports(),
            observeAlbum = ObserveAlbum(items),
            renameAlbum = RenameAlbum(items, ioContext = dispatcher),
            deleteAlbum = DeleteAlbum(items, ioContext = dispatcher),
            observeAlbums = ObserveAlbums(items),
            createAlbum = CreateAlbum(items, ioContext = dispatcher),
            fileItems = FileItems(items, ioContext = dispatcher),
            mainContext = dispatcher,
            progressInterval = Duration.ZERO,
            pickingDelay = Duration.ZERO,
            stageGrace = Duration.ZERO,
            exportTools = tools,
        )
    }

    private fun opened(state: ExportState?): ExportState.Asking = assertIs(state)

    // The viewer.

    @Test
    fun the_viewer_offers_no_export_without_somewhere_to_export_to() =
        runTest {
            val viewer = viewer(byteArrayOf(1), tools = null)

            viewer.requestExport()

            assertNull(viewer.export)
        }

    @Test
    fun the_viewer_exports_the_item_shown_by_its_name() =
        runTest {
            val viewer = viewer(byteArrayOf(3))

            viewer.requestExport()

            val asking = opened(viewer.export?.state?.value)
            assertEquals(1, asking.files)
            assertEquals("three.png", asking.onlyName)
            assertEquals(0, asking.unreadable)
            assertFalse(asking.openInFirst, "Export opens on Save to…")
        }

    /** From a page the viewer cannot show, the same dialog opens on the item shown — with Open in… first. */
    @Test
    fun the_viewer_opens_the_item_shown_for_open_in() =
        runTest {
            val viewer = viewer(byteArrayOf(3), tools = tools(sharing = true))

            viewer.requestOpenIn()

            val asking = opened(viewer.export?.state?.value)
            assertEquals("three.png", asking.onlyName)
            assertTrue(asking.openInFirst)
        }

    /** The export says whether it can hand files to another app, so a screen can offer Open in… only where it can. */
    @Test
    fun the_export_says_whether_it_can_hand_off() =
        runTest {
            assertEquals(false, viewer(byteArrayOf(3)).export?.handsOff)
            assertEquals(true, viewer(byteArrayOf(3), tools = tools(sharing = true)).export?.handsOff)
        }

    /** The page's Open in… exists only where the export can hand files over, and opens the dialog for it. */
    @Test
    fun the_pages_open_in_is_there_only_where_the_export_can_hand_off() =
        runTest {
            val none = viewer(byteArrayOf(3), tools = null)
            assertNull(openInAction(none.export, none::requestOpenIn), "no export")
            val saveOnly = viewer(byteArrayOf(3))
            assertNull(openInAction(saveOnly.export, saveOnly::requestOpenIn), "an export with no hand-off")

            val viewer = viewer(byteArrayOf(3), tools = tools(sharing = true))
            assertNotNull(openInAction(viewer.export, viewer::requestOpenIn)).invoke()

            assertTrue(opened(viewer.export?.state?.value).openInFirst)
        }

    @Test
    fun an_item_shown_whose_name_would_not_open_is_counted_and_never_named() =
        runTest {
            val viewer = viewer(byteArrayOf(2))

            viewer.requestExport()

            val asking = opened(viewer.export?.state?.value)
            assertEquals(1, asking.files)
            assertNull(asking.onlyName)
            assertEquals(1, asking.unreadable)
        }

    // The gallery.

    @Test
    fun the_gallery_offers_no_export_without_somewhere_to_export_to() =
        runTest {
            val gallery = gallery(tools = null)
            gallery.selectItem(byteArrayOf(1))

            gallery.exportSelection()

            assertNull(gallery.export)
        }

    @Test
    fun the_gallery_exports_the_selection_and_keeps_it() =
        runTest {
            val gallery = gallery()
            gallery.selectItem(byteArrayOf(3))
            gallery.toggleItem(byteArrayOf(1))

            gallery.exportSelection()

            val asking = opened(gallery.export?.state?.value)
            assertEquals(2, asking.files)
            assertNull(asking.onlyName)
            assertEquals(0, asking.unreadable)
            assertEquals(2, gallery.state.value.selection.count, "exporting changes nothing in the vault")
        }

    @Test
    fun one_selected_item_is_exported_by_its_name() =
        runTest {
            val gallery = gallery()
            gallery.selectItem(byteArrayOf(1))

            gallery.exportSelection()

            assertEquals("one.jpg", opened(gallery.export?.state?.value).onlyName)
        }

    @Test
    fun a_selected_item_whose_name_would_not_open_is_counted_and_never_named() =
        runTest {
            val gallery = gallery()
            gallery.selectItem(byteArrayOf(1))
            gallery.toggleItem(byteArrayOf(2))

            gallery.exportSelection()

            val asking = opened(gallery.export?.state?.value)
            assertEquals(2, asking.files)
            assertNull(asking.onlyName)
            assertEquals(1, asking.unreadable)
        }

    @Test
    fun the_gallery_exports_nothing_with_nothing_selected_or_while_a_delete_is_asked() =
        runTest {
            val gallery = gallery()
            gallery.exportSelection()
            assertEquals(ExportState.Closed, gallery.export?.state?.value, "nothing selected")

            gallery.selectItem(byteArrayOf(1))
            gallery.requestDeleteSelection()
            gallery.exportSelection()
            assertEquals(ExportState.Closed, gallery.export?.state?.value, "a delete is being asked")
        }

    @Test
    fun back_closes_the_export_before_it_leaves_selecting() =
        runTest {
            val gallery = gallery()
            gallery.selectItem(byteArrayOf(1))
            gallery.exportSelection()

            back.back()

            assertEquals(ExportState.Closed, gallery.export?.state?.value)
            assertEquals(true, gallery.state.value.selection.active, "the same press also left selecting")
            back.back()
            assertEquals(false, gallery.state.value.selection.active)
        }
}
