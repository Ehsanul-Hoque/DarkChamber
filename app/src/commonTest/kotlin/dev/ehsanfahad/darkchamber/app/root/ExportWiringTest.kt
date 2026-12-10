package dev.ehsanfahad.darkchamber.app.root

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import dev.ehsanfahad.darkchamber.app.FakeFilePicker
import dev.ehsanfahad.darkchamber.app.FakePhotoPicker
import dev.ehsanfahad.darkchamber.app.VaultBootstrap
import dev.ehsanfahad.darkchamber.app.export.ShareCopy
import dev.ehsanfahad.darkchamber.app.share.ShareSheet
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesKeeper
import dev.ehsanfahad.darkchamber.app.testSqlDriver
import dev.ehsanfahad.darkchamber.core.crypto.CryptoEngine
import dev.ehsanfahad.darkchamber.core.crypto.CryptographyKotlinEngine
import dev.ehsanfahad.darkchamber.core.crypto.DchmCodec
import dev.ehsanfahad.darkchamber.core.crypto.DefaultKeyDerivation
import dev.ehsanfahad.darkchamber.core.crypto.PassphraseKdfProfile
import dev.ehsanfahad.darkchamber.core.crypto.VaultSession
import dev.ehsanfahad.darkchamber.core.db.CatalogStore
import dev.ehsanfahad.darkchamber.core.model.NotSavedKind
import dev.ehsanfahad.darkchamber.core.model.NotSavedReason
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.model.VaultItemKind
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import dev.ehsanfahad.darkchamber.core.vault.VaultObjects
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.api.FilePicker
import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff
import dev.ehsanfahad.darkchamber.feature.vault.api.PhotoPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenDisplay
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenOrientation
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultGalleryComponent
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultViewerComponent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.RawSink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The host hands both screens the platform's export picker from the graph and **the root's own record** — so an
 * export writes a real item, read and verified through the real vault, and an export a lock stopped is the next
 * unlocked screen's to tell. With no picker in the graph, neither screen offers an export.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExportWiringTest {
    private val testDir = Path(SystemTemporaryDirectory, "vexp-${Random.nextULong()}")
    private val engine = CryptographyKotlinEngine()
    private val lifecycle = LifecycleRegistry().apply { resume() }
    private val record = NotSavedRecord()

    @AfterTest
    fun cleanup() = deleteRecursively(testDir)

    /** A folder in memory; [onWrite] runs before every write, so a test can lock partway. */
    private class MemoryFolder(
        private val onWrite: () -> Unit = {},
    ) : ExportDestination {
        val files = linkedMapOf<String, Buffer>()

        override fun create(item: ExportItem): Outcome<ExportFile> {
            val written = Buffer()
            files[item.name] = written
            val file =
                object : ExportFile {
                    override val sink: RawSink =
                        object : RawSink {
                            override fun write(
                                source: Buffer,
                                byteCount: Long,
                            ) {
                                onWrite()
                                written.write(source, byteCount)
                            }

                            override fun flush() = Unit

                            override fun close() = Unit
                        }

                    override fun delete(): Boolean {
                        files.remove(item.name)
                        return true
                    }
                }
            return Outcome.Ok(file)
        }

        override fun failureOf(error: Throwable): VaultError = VaultError.Io(error)

        override fun close() = Unit
    }

    private var folder = MemoryFolder()

    /** The graph's screen controls; records only whether the screen is held awake. */
    private class AwakeDisplay : ScreenDisplay {
        val awake = mutableListOf<Boolean>()

        override fun brightness(): Float = 0.5f

        override fun setBrightness(level: Float?) = Unit

        override fun setOrientation(orientation: ScreenOrientation) = Unit

        override fun keepScreenOn(on: Boolean) {
            awake += on
        }
    }

    private val display = AwakeDisplay()

    private val picker =
        object : ExportPicker {
            override suspend fun pickDestination(items: List<ExportItem>): ExportDestination = folder
        }

    /** The platform's sheet: records what it was offered, and picks — handing the copies over as a pick does. */
    private class PickingSheet : ShareSheet {
        val offers = mutableListOf<Pair<List<ShareCopy>, Boolean>>()

        override val offersKeepChoice: Boolean = true

        override suspend fun offer(
            copies: List<ShareCopy>,
            openIn: Boolean,
            onPicked: () -> Boolean,
        ): Handoff {
            offers += copies to openIn
            onPicked()
            return Handoff.Picked
        }
    }

    private val sheet = PickingSheet()

    private fun graph(
        withPicker: Boolean,
        sharing: SharedCopiesKeeper?,
        withSheet: Boolean,
    ): Module =
        module {
            single<CryptoEngine> { engine }
            single<FilePicker> { FakeFilePicker() }
            single<PhotoPicker> { FakePhotoPicker() }
            if (withPicker) single<ExportPicker> { picker }
            single<ScreenDisplay> { display }
            if (sharing != null) single<SharedCopiesKeeper> { sharing }
            if (withSheet) single<ShareSheet> { sheet }
        }

    /**
     * The app's keeper over [open]'s own shared copies' folder, on the test's clock — a clock that moves, since the
     * keeper waits for its deadline and the test's end runs that wait out.
     */
    private fun TestScope.keeperOf(open: VaultBootstrap.OpenVault): SharedCopiesKeeper =
        SharedCopiesKeeper(
            area = open.storage.sharedCopies,
            now = { 1_000L + testScheduler.currentTime },
            mainContext = UnconfinedTestDispatcher(testScheduler),
        )

    private fun TestScope.component(
        open: VaultBootstrap.OpenVault,
        withPicker: Boolean = true,
        sharing: SharedCopiesKeeper? = null,
        withSheet: Boolean = sharing != null,
        onLock: () -> Unit = {},
    ): DefaultUnlockedComponent {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return DefaultUnlockedComponent(
            componentContext = DefaultComponentContext(lifecycle = lifecycle, backHandler = BackDispatcher()),
            vault = open,
            koin = koinApplication { modules(graph(withPicker, sharing, withSheet)) }.koin,
            mainContext = dispatcher,
            ioContext = dispatcher,
            mapContext = dispatcher,
            releaseContext = dispatcher,
            pdfContext = { dispatcher },
            notSavedRecord = record,
            onLock = onLock,
            onLeave = {},
        )
    }

    private val DefaultUnlockedComponent.gallery: VaultGalleryComponent
        get() = assertIs<UnlockedChild.Gallery>(stack.value.active.instance).component

    private val DefaultUnlockedComponent.viewer: VaultViewerComponent
        get() = assertIs<UnlockedChild.Viewer>(stack.value.active.instance).component

    private fun importText(
        open: VaultBootstrap.OpenVault,
        name: String,
        words: String,
    ): ByteArray {
        val imported =
            vaultObjects(open).importObject(
                kind = VaultItemKind.FILE.code,
                name = name,
                mime = "text/plain",
                openSource = { Buffer().apply { write(words.encodeToByteArray()) } },
            )
        return (imported as Outcome.Ok).value
    }

    @Test
    fun without_a_picker_in_the_graph_neither_screen_offers_an_export() =
        runTest {
            val open = openVault()
            val id = importText(open, "notes.txt", "plain words")
            val component = component(open, withPicker = false)

            assertNull(component.gallery.export)
            component.gallery.tapItem(id.copyOf())
            assertNull(component.viewer.export)
        }

    @Test
    fun the_viewer_exports_the_item_shown_read_and_verified_through_the_vault() =
        runTest {
            val open = openVault()
            val id = importText(open, "notes.txt", "plain words")
            val component = component(open)
            component.gallery.tapItem(id.copyOf())
            val export = assertNotNull(component.viewer.export)

            component.viewer.requestExport()
            export.saveTo()

            assertEquals(ExportState.Done(1, 0, 0, 0, 0, 0), export.state.value)
            assertContentEquals("plain words".encodeToByteArray(), folder.files.getValue("notes.txt").readByteArray())
        }

    @Test
    fun a_lock_during_an_export_is_told_on_the_next_unlocked_screen() =
        runTest {
            val open = openVault()
            val first = importText(open, "a.txt", "first")
            val second = importText(open, "b.txt", "second")
            lateinit var component: DefaultUnlockedComponent
            var locked = false
            folder =
                MemoryFolder(
                    onWrite = {
                        if (!locked) {
                            locked = true
                            component.lock()
                        }
                    },
                )
            // The root answers a lock by putting the locked screen in the subtree's place, which destroys it.
            component = component(open, onLock = { lifecycle.destroy() })
            component.gallery.selectItem(first.copyOf())
            component.gallery.toggleItem(second.copyOf())
            val export = assertNotNull(component.gallery.export)

            component.gallery.exportSelection()
            export.saveTo()

            assertFalse(open.session.isOpen, "the lock was the subtree's own")
            assertEquals(1, record.summary.value.count(NotSavedKind.Export, NotSavedReason.Locked))
            assertEquals(1, folder.files.size, "the file written as the lock came finished; the other never began")
            assertEquals(listOf(true, false), display.awake, "the lock let the screen sleep")
        }

    @Test
    fun the_gallerys_export_keeps_the_graphs_screen_on_while_it_writes() =
        runTest {
            val open = openVault()
            val id = importText(open, "notes.txt", "plain words")
            var whileWriting: List<Boolean> = emptyList()
            folder = MemoryFolder(onWrite = { whileWriting = display.awake.toList() })
            val component = component(open)
            component.gallery.selectItem(id.copyOf())
            val export = assertNotNull(component.gallery.export)

            component.gallery.exportSelection()
            export.saveTo()

            assertIs<ExportState.Done>(export.state.value)
            assertEquals(listOf(true), whileWriting)
            assertEquals(listOf(true, false), display.awake)
        }

    // ---- sharing ---------------------------------------------------------------------------------

    /** Without the platform's sheet in the graph — the keeper alone is not enough — neither screen offers a share. */
    @Test
    fun without_a_sheet_in_the_graph_neither_screen_hands_off() =
        runTest {
            val open = openVault()
            val id = importText(open, "notes.txt", "plain words")
            val component = component(open, sharing = keeperOf(open), withSheet = false)

            assertFalse(assertNotNull(component.gallery.export).handsOff)
            component.gallery.tapItem(id.copyOf())
            assertFalse(assertNotNull(component.viewer.export).handsOff)
        }

    /**
     * The gallery's Share writes the item's copy into the vault folder's shared copies, read and verified through the
     * vault, offers it through the graph's sheet, and the pick locks the vault — the subtree's own lock — while the
     * copy stays for the app picked.
     */
    @Test
    fun the_gallerys_share_hands_the_copy_over_and_the_pick_locks_the_vault() =
        runTest {
            val open = openVault()
            val id = importText(open, "notes.txt", "plain words")
            val component = component(open, sharing = keeperOf(open), onLock = { lifecycle.destroy() })
            component.gallery.selectItem(id.copyOf())
            val export = assertNotNull(component.gallery.export)
            assertTrue(export.handsOff)

            component.gallery.exportSelection()
            export.share()

            val (offered, openIn) = sheet.offers.single()
            assertFalse(openIn)
            val copy = offered.single().copy
            assertEquals("notes.txt", copy.path.name)
            assertContentEquals(
                "plain words".encodeToByteArray(),
                SystemFileSystem.source(copy.path).buffered().use { it.readByteArray() },
            )
            assertFalse(open.session.isOpen, "the pick locked the vault")
            assertEquals(1, (open.storage.sharedCopies.list() as Outcome.Ok).value.size, "kept for the app picked")
        }

    /** The viewer's Open in… goes through the same sheet and keeper, and its pick locks the vault too. */
    @Test
    fun the_viewers_open_in_hands_its_one_copy_over_and_locks() =
        runTest {
            val open = openVault()
            val id = importText(open, "report.docx", "a document")
            val component = component(open, sharing = keeperOf(open), onLock = { lifecycle.destroy() })
            component.gallery.tapItem(id.copyOf())
            val export = assertNotNull(component.viewer.export)
            assertTrue(export.handsOff)

            component.viewer.requestOpenIn()
            export.openIn()

            val (offered, openIn) = sheet.offers.single()
            assertTrue(openIn)
            assertEquals(
                "report.docx",
                offered
                    .single()
                    .copy.path.name,
            )
            assertFalse(open.session.isOpen, "the pick locked the vault")
        }

    // ---- the vault -------------------------------------------------------------------------------

    private fun vaultObjects(open: VaultBootstrap.OpenVault): VaultObjects =
        VaultObjects(
            session = open.session,
            storage = open.storage,
            catalog = open.catalog,
            codec = DchmCodec(engine),
            clock = { 1_000L },
            random = engine::randomBytes,
        )

    private fun TestScope.openVault(): VaultBootstrap.OpenVault {
        val cheap = PassphraseKdfProfile.Argon2id(memoryKib = 256, iterations = 1, parallelism = 1)
        val session =
            VaultSession
                .createVault(
                    engine,
                    DefaultKeyDerivation(engine),
                    "pw".encodeToByteArray(),
                    cheap,
                ).session
        val root = Path(testDir, "vault-${Random.nextULong()}")
        SystemFileSystem.createDirectories(Path(root, "tmp"))
        val catalog =
            (
                CatalogStore.create(
                    testSqlDriver(),
                    UnconfinedTestDispatcher(testScheduler),
                ) as Outcome.Ok
            ).value
        return VaultBootstrap.OpenVault(session, VaultStorage(root), catalog)
    }

    private fun deleteRecursively(path: Path) {
        val md = SystemFileSystem.metadataOrNull(path) ?: return
        if (md.isDirectory) for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        SystemFileSystem.delete(path, mustExist = false)
    }
}
