package dev.ehsanfahad.darkchamber.feature.vault.presentation

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import dev.ehsanfahad.darkchamber.core.model.ItemFilter
import dev.ehsanfahad.darkchamber.core.model.NotSavedReporter
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.feature.vault.BytesRangeReader
import dev.ehsanfahad.darkchamber.feature.vault.FakeExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.FakePlayer
import dev.ehsanfahad.darkchamber.feature.vault.FakePlayerFactory
import dev.ehsanfahad.darkchamber.feature.vault.FakeRangeReader
import dev.ehsanfahad.darkchamber.feature.vault.FakeScreenDisplay
import dev.ehsanfahad.darkchamber.feature.vault.FakeVaultItems
import dev.ehsanfahad.darkchamber.feature.vault.IdleVaultImports
import dev.ehsanfahad.darkchamber.feature.vault.ManualDispatcher
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItem
import dev.ehsanfahad.darkchamber.feature.vault.api.PlayerState
import dev.ehsanfahad.darkchamber.feature.vault.api.PlayerTracks
import dev.ehsanfahad.darkchamber.feature.vault.api.TrackSupport
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultExport
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerPage
import dev.ehsanfahad.darkchamber.feature.vault.data.RangeReaderPlanSource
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
import dev.ehsanfahad.darkchamber.feature.vault.readableMeta
import dev.ehsanfahad.darkchamber.feature.vault.summary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration

/**
 * The screen kept on while an export writes, as each screen wires it: the gallery's export alone, and the
 * viewer's beside a page that plays — where neither may let the screen sleep under the other.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExportScreenOnTest {
    private val lifecycle = LifecycleRegistry().apply { resume() }
    private val back = BackDispatcher()
    private val display = FakeScreenDisplay()
    private val players = FakePlayerFactory()
    private val clipId = byteArrayOf(3, 0x3C)
    private val words = "plain words".encodeToByteArray()

    /** Runs as each file's write starts. */
    private var onWrite: () -> Unit = {}

    private val items =
        FakeVaultItems(
            onOpenRange = { Outcome.Ok(FakeRangeReader()) },
            onOpenWanted = { _, sink, _ ->
                onWrite()
                val whole = Buffer().apply { write(words) }
                sink.write(whole, whole.size)
                Outcome.Ok(Unit)
            },
        ).apply {
            summaries.value = listOf(summary(clipId, readableMeta("clip.mp4", "video/mp4"), size = words.size.toLong()))
        }

    /**
     * Every check finds the words, which no cleaner recognises: the file leaves as stored. The reads run on a
     * dispatcher of their own, as in the app — so what a read does to the screen reaches it at once, not queued
     * behind the read.
     */
    private fun TestScope.tools(): ExportTools {
        val io = StandardTestDispatcher(testScheduler)
        return ExportTools(
            plan =
                PlanExport(
                    openSource = { _, wanted -> Outcome.Ok(RangeReaderPlanSource(BytesRangeReader(words), wanted)) },
                    ioContext = io,
                ),
            write = WriteExport(items, NotSavedReporter { _, _, _ -> }, io),
            picker = FakeExportPicker(),
        )
    }

    private fun TestScope.viewer() =
        ViewerComponent<Unit>(
            componentContext = DefaultComponentContext(lifecycle, backHandler = back),
            observeGallery = ObserveGallery(items),
            observeAlbum = ObserveAlbum(items),
            load = { _: GalleryItem, _: Int -> LoadedPage.Page(ViewerPage.CantShow) },
            shred = { Outcome.Ok(Unit) },
            filter = ItemFilter.All,
            controls = GalleryControls(),
            startId = clipId,
            onBack = {},
            openRange = items::openRange,
            playerFactory = players,
            display = display,
            mainContext = UnconfinedTestDispatcher(testScheduler),
            ioContext = UnconfinedTestDispatcher(testScheduler),
            releaseContext = ManualDispatcher(),
            exportTools = tools(),
        ).also { it.viewportMeasured(1_000, 2_000) }

    private fun TestScope.gallery(): DefaultVaultGalleryComponent {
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
            exportTools = tools(),
            display = display,
        )
    }

    private val awake: List<String> get() = display.calls.filter { it.startsWith("awake") }

    private val player: FakePlayer get() = players.made.last()

    private val tracks = PlayerTracks(TrackSupport.Playable, TrackSupport.Playable)
    private val playing = PlayerState(playing = true, tracks = tracks)

    /** Opens [export]'s dialog with [open], lets the check finish, and saves. */
    private fun TestScope.exportWith(
        open: () -> Unit,
        export: () -> VaultExport?,
    ): VaultExport {
        open()
        advanceUntilIdle()
        val opened = assertNotNull(export())
        opened.saveTo()
        advanceUntilIdle()
        return opened
    }

    @Test
    fun the_gallerys_export_keeps_the_screen_on_while_it_writes() =
        runTest {
            val gallery = gallery()
            var whileWriting: List<String> = emptyList()
            onWrite = { whileWriting = awake }
            gallery.selectItem(clipId)

            val export = exportWith(gallery::exportSelection) { gallery.export }

            assertIs<ExportState.Done>(export.state.value)
            assertEquals(listOf("awake:true"), whileWriting)
            assertEquals(listOf("awake:true", "awake:false"), awake)
        }

    @Test
    fun a_page_that_stops_playing_while_the_viewer_exports_does_not_let_the_screen_sleep() =
        runTest {
            val viewer = viewer()
            player.report(playing)
            var afterThePause: List<String> = emptyList()
            onWrite = {
                player.report(playing.copy(playing = false))
                afterThePause = awake
            }

            val export = exportWith(viewer::requestExport) { viewer.export }

            assertIs<ExportState.Done>(export.state.value)
            assertEquals(listOf("awake:true"), afterThePause, "the pause let the screen sleep mid-export")
            assertEquals(listOf("awake:true", "awake:false"), awake)
        }

    @Test
    fun an_export_that_ends_while_a_page_plays_does_not_let_the_screen_sleep() =
        runTest {
            val viewer = viewer()
            player.report(playing)

            val export = exportWith(viewer::requestExport) { viewer.export }

            assertIs<ExportState.Done>(export.state.value)
            assertEquals(listOf("awake:true"), awake, "the export's end let a playing page sleep")
            player.report(playing.copy(playing = false))
            assertEquals(listOf("awake:true", "awake:false"), awake)
        }

    private fun FakePlayer.report(state: PlayerState) {
        this.state.value = state
    }
}
