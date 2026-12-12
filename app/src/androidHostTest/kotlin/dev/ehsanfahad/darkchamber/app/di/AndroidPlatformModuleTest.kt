package dev.ehsanfahad.darkchamber.app.di

import android.content.Context
import android.content.ContextWrapper
import dev.ehsanfahad.darkchamber.app.camera.AndroidCameraController
import dev.ehsanfahad.darkchamber.app.export.AndroidExportPicker
import dev.ehsanfahad.darkchamber.app.image.AndroidViewerImageDecoder
import dev.ehsanfahad.darkchamber.app.link.AndroidLinkOpener
import dev.ehsanfahad.darkchamber.app.pdf.AndroidPdfRenderer
import dev.ehsanfahad.darkchamber.app.player.AndroidScreenDisplay
import dev.ehsanfahad.darkchamber.app.player.AndroidVaultPlayerFactory
import dev.ehsanfahad.darkchamber.app.share.AndroidDeletionWake
import dev.ehsanfahad.darkchamber.app.share.AndroidShareSheet
import dev.ehsanfahad.darkchamber.app.share.AndroidSharedCopiesNotice
import dev.ehsanfahad.darkchamber.app.share.DeletionWake
import dev.ehsanfahad.darkchamber.app.share.ShareSheet
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesNotice
import dev.ehsanfahad.darkchamber.app.system.SystemUiHandoff
import dev.ehsanfahad.darkchamber.app.thumbnail.AndroidThumbnailEncoder
import dev.ehsanfahad.darkchamber.core.vault.ThumbnailEncoder
import dev.ehsanfahad.darkchamber.feature.camera.api.CameraController
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.LinkOpener
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenDisplay
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPdfRenderer
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPlayerFactory
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerImageDecoder
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertIs

/**
 * The real Android platform module binds a thumbnail encoder.
 *
 * This is the only thing standing between a deleted binding and a build that quietly stops making
 * thumbnails forever: the session resolves the encoder *optionally*, because a missing cache must
 * never stop a vault opening, and the price of that choice is that nothing else would complain.
 *
 * Only the encoder is resolved — the rest of the module wants a real `Context`, and those bindings
 * are proven by the instrumented tests.
 *
 * **There is no `PlatformContext` binding on Android to assert**, and this comment used to say the
 * opposite. When there was one, resolving it here recursed into a `StackOverflowError`, which was
 * written off as a limitation of host testing; it was the graph reporting that the definition
 * resolved to itself, and a fresh install crashed on launch for exactly that reason. The type is an
 * alias for `Context`, so `androidContext(app)` already provides it and nothing else should.
 * A source rule now fails the build if one comes back; the iOS counterpart is asserted, because
 * there the type is Coil's own and can simply be asked for.
 */
class AndroidPlatformModuleTest {
    /**
     * The real camera is bound — for the encoder's reason: the session falls back to a camera that
     * says it is unavailable when none is, so a deleted binding would ship as a camera that never
     * works and nothing else would complain. Constructing it touches no framework API, so a bare
     * context is enough to resolve it here.
     */
    @Test
    fun the_platform_module_binds_the_android_camera() {
        val app =
            koinApplication {
                modules(module { single<Context> { ContextWrapper(null) } }, platformModule())
            }
        try {
            assertIs<AndroidCameraController>(app.koin.get<CameraController>())
        } finally {
            app.close()
        }
    }

    /** The viewer has no fallback decoder; a missing binding would be a viewer that draws nothing. */
    @Test
    fun the_platform_module_binds_the_android_viewer_decoder() {
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<AndroidViewerImageDecoder>(app.koin.getOrNull<ViewerImageDecoder>())
        } finally {
            app.close()
        }
    }

    /**
     * The player and the display are resolved optionally — without them a video page shows its badge
     * — so a deleted binding would ship as a viewer that never plays, and nothing else would complain.
     */
    @Test
    fun the_platform_module_binds_the_android_player_and_display() {
        val app =
            koinApplication {
                modules(module { single<Context> { ContextWrapper(null) } }, platformModule())
            }
        try {
            assertIs<AndroidVaultPlayerFactory>(app.koin.getOrNull<VaultPlayerFactory>())
            assertIs<AndroidScreenDisplay>(app.koin.getOrNull<ScreenDisplay>())
        } finally {
            app.close()
        }
    }

    /** Resolved optionally too — without it a PDF shows its badge — so a deleted binding would pass unnoticed. */
    @Test
    fun the_platform_module_binds_the_android_pdf_renderer() {
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<AndroidPdfRenderer>(app.koin.getOrNull<VaultPdfRenderer>())
        } finally {
            app.close()
        }
    }

    /** Resolved optionally — without it no link opens — so a deleted binding would pass unnoticed. */
    @Test
    fun the_platform_module_binds_the_android_link_opener() {
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<AndroidLinkOpener>(app.koin.getOrNull<LinkOpener>())
        } finally {
            app.close()
        }
    }

    /** Where an export goes: the save dialog or a folder, through the same handoff as the import pickers. */
    @Test
    fun the_platform_module_binds_the_android_export_picker() {
        val app = koinApplication { modules(module { single { SystemUiHandoff() } }, platformModule()) }
        try {
            assertIs<AndroidExportPicker>(app.koin.getOrNull<ExportPicker>())
        } finally {
            app.close()
        }
    }

    /**
     * Share and Open in…: resolved optionally — without the sheet neither is offered — so a deleted binding would ship
     * as an export with no way to hand a file to another app, and nothing else would complain.
     */
    @Test
    fun the_platform_module_binds_the_android_share_sheet() {
        val app =
            koinApplication {
                modules(
                    module {
                        single<Context> { ContextWrapper(null) }
                        single { SystemUiHandoff() }
                    },
                    platformModule(),
                )
            }
        try {
            assertIs<AndroidShareSheet>(app.koin.getOrNull<ShareSheet>())
        } finally {
            app.close()
        }
    }

    /**
     * The wake that deletes shared copies while the app is not running: resolved optionally — iOS has none — so a
     * deleted binding would leave copies on the phone until the app is next opened, and nothing else would complain.
     */
    @Test
    fun the_platform_module_binds_the_android_deletion_wake() {
        val app =
            koinApplication {
                modules(module { single<Context> { ContextWrapper(null) } }, platformModule())
            }
        try {
            assertIs<AndroidDeletionWake>(app.koin.getOrNull<DeletionWake>())
        } finally {
            app.close()
        }
    }

    /** The notification of the shared copies: resolved optionally — iOS has none — so a deleted binding would pass. */
    @Test
    fun the_platform_module_binds_the_android_shared_copies_notice() {
        val app =
            koinApplication {
                modules(module { single<Context> { ContextWrapper(null) } }, platformModule())
            }
        try {
            assertIs<AndroidSharedCopiesNotice>(app.koin.getOrNull<SharedCopiesNotice>())
        } finally {
            app.close()
        }
    }

    @Test
    fun the_platform_module_binds_the_android_thumbnail_encoder() {
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<AndroidThumbnailEncoder>(app.koin.get<ThumbnailEncoder>())
        } finally {
            app.close()
        }
    }
}
