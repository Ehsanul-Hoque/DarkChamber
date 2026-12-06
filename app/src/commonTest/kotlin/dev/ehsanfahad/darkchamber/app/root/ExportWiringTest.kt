package dev.ehsanfahad.darkchamber.app.root

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import dev.ehsanfahad.darkchamber.app.FakeFilePicker
import dev.ehsanfahad.darkchamber.app.FakePhotoPicker
import dev.ehsanfahad.darkchamber.app.VaultBootstrap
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

    private fun graph(withPicker: Boolean): Module =
        module {
            single<CryptoEngine> { engine }
            single<FilePicker> { FakeFilePicker() }
            single<PhotoPicker> { FakePhotoPicker() }
            if (withPicker) single<ExportPicker> { picker }
            single<ScreenDisplay> { display }
        }

    private fun TestScope.component(
        open: VaultBootstrap.OpenVault,
        withPicker: Boolean = true,
        onLock: () -> Unit = {},
    ): DefaultUnlockedComponent {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return DefaultUnlockedComponent(
            componentContext = DefaultComponentContext(lifecycle = lifecycle, backHandler = BackDispatcher()),
            vault = open,
            koin = koinApplication { modules(graph(withPicker)) }.koin,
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
