package dev.ehsanfahad.darkchamber.app

import dev.ehsanfahad.darkchamber.app.di.CatalogProvider
import dev.ehsanfahad.darkchamber.app.di.commonAppModule
import dev.ehsanfahad.darkchamber.app.share.DeletionWake
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesKeeper
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesNotice
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesState
import dev.ehsanfahad.darkchamber.core.crypto.SecureKeyStore
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * The composition root resolves: `commonAppModule` + a test platform module (fake keystore, stub
 * resolver, uninvoked catalog opener) construct a [VaultBootstrap]. The real platform bindings
 * (Context / Documents / Keystore / driver) are proven by the instrumented tests;
 * this only asserts the graph wires up. The round-trip behaviour is covered separately.
 */
class CompositionRootTest {
    private val testPlatformModule: Module =
        module {
            single<VaultRootResolver> {
                object : VaultRootResolver {
                    override fun resolve(): Outcome<Path> =
                        Outcome.Err(VaultError.Io(IllegalStateException("stub resolver not invoked")))
                }
            }
            single<SecureKeyStore> { FakeSecureKeyStore() }
            single<CatalogProvider> {
                CatalogProvider { error("catalog opener not invoked during graph construction") }
            }
        }

    @Test
    fun graph_resolves_vault_bootstrap() {
        val app = koinApplication { modules(commonAppModule, testPlatformModule) }
        try {
            assertNotNull(app.koin.get<VaultBootstrap>())
        } finally {
            app.close()
        }
    }

    /**
     * The process's keeper of shared copies wakes the app through the platform's wake and shows the platform's notice,
     * when the graph has them — so the copies are deleted on time though the app was killed, and the user sees them
     * from another app. Without them nothing would complain: the keeper takes neither.
     */
    @Test
    fun the_keeper_uses_the_graphs_wake_and_notice() {
        val dir = Path(SystemTemporaryDirectory, "crt-${Random.nextULong()}")
        val cancelled = mutableListOf<Unit>()
        val wake =
            object : DeletionWake {
                override fun set(deadline: Long) = Unit

                override fun cancel() {
                    cancelled += Unit
                }
            }
        val shown = mutableListOf<SharedCopiesState>()
        val notice =
            object : SharedCopiesNotice {
                override fun show(state: SharedCopiesState) {
                    shown += state
                }
            }
        val app =
            koinApplication {
                modules(
                    commonAppModule,
                    module {
                        single<VaultRootResolver> { DirectoryVaultRootResolver(dir) }
                        single<DeletionWake> { wake }
                        single<SharedCopiesNotice> { notice }
                    },
                )
            }
        try {
            app.koin.get<SharedCopiesKeeper>().deleteNow()

            assertEquals(1, cancelled.size, "nothing kept: the wake was cancelled")
            assertEquals(listOf<SharedCopiesState>(SharedCopiesState.None), shown, "and the notice taken away")
        } finally {
            app.close()
            deleteRecursively(dir)
        }
    }

    private fun deleteRecursively(path: Path) {
        val md = SystemFileSystem.metadataOrNull(path) ?: return
        if (md.isDirectory) for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        SystemFileSystem.delete(path, mustExist = false)
    }
}
