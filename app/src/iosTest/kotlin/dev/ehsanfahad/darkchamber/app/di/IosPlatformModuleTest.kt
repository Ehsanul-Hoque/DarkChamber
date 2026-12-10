package dev.ehsanfahad.darkchamber.app.di

import coil3.PlatformContext
import dev.ehsanfahad.darkchamber.app.camera.IosCameraController
import dev.ehsanfahad.darkchamber.app.export.IosExportPicker
import dev.ehsanfahad.darkchamber.app.image.IosViewerImageDecoder
import dev.ehsanfahad.darkchamber.app.link.IosLinkOpener
import dev.ehsanfahad.darkchamber.app.media.IosScreenDisplay
import dev.ehsanfahad.darkchamber.app.media.IosVaultPlayerFactory
import dev.ehsanfahad.darkchamber.app.pdf.IosPdfRenderer
import dev.ehsanfahad.darkchamber.app.share.DeletionWake
import dev.ehsanfahad.darkchamber.app.share.IosShareSheet
import dev.ehsanfahad.darkchamber.app.share.ShareSheet
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesNotice
import dev.ehsanfahad.darkchamber.app.thumbnail.IosThumbnailEncoder
import dev.ehsanfahad.darkchamber.core.vault.ThumbnailEncoder
import dev.ehsanfahad.darkchamber.feature.camera.api.CameraController
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.LinkOpener
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenDisplay
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPdfRenderer
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPlayerFactory
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerImageDecoder
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The real iOS platform module binds a thumbnail encoder — the counterpart to the Android check,
 * and for the same reason: the session resolves the encoder optionally so that a missing binding
 * cannot stop a vault opening, which leaves this test as the only thing that would notice one
 * going missing.
 */
class IosPlatformModuleTest {
    @Test
    fun the_platform_module_binds_the_ios_viewer_decoder() {
        // The viewer has no fallback decoder; a missing binding would be a viewer that draws nothing.
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<IosViewerImageDecoder>(app.koin.getOrNull<ViewerImageDecoder>())
        } finally {
            app.close()
        }
    }

    @Test
    fun the_platform_module_binds_the_ios_player_and_display() {
        // Both resolved optionally (a video page then shows its badge), so only this would notice.
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<IosVaultPlayerFactory>(app.koin.getOrNull<VaultPlayerFactory>())
            assertIs<IosScreenDisplay>(app.koin.getOrNull<ScreenDisplay>())
        } finally {
            app.close()
        }
    }

    @Test
    fun the_platform_module_binds_the_ios_pdf_renderer() {
        // Resolved optionally (a PDF then shows its badge), so only this would notice it missing.
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<IosPdfRenderer>(app.koin.getOrNull<VaultPdfRenderer>())
        } finally {
            app.close()
        }
    }

    @Test
    fun the_platform_module_binds_the_ios_export_picker() {
        // Where an export goes; constructing it presents nothing, so it can be resolved here.
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<IosExportPicker>(app.koin.getOrNull<ExportPicker>())
        } finally {
            app.close()
        }
    }

    @Test
    fun the_platform_module_binds_the_ios_link_opener() {
        // Resolved optionally (no link then opens), so only this would notice it missing.
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<IosLinkOpener>(app.koin.getOrNull<LinkOpener>())
        } finally {
            app.close()
        }
    }

    /**
     * Share and Open in…: resolved optionally (neither is offered without it), so only this would notice it missing.
     * iOS binds no deletion wake and no notice: its copies go as the sheet closes.
     */
    @Test
    fun the_platform_module_binds_the_ios_share_sheet_and_nothing_running_later() {
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<IosShareSheet>(app.koin.getOrNull<ShareSheet>())
            assertNull(app.koin.getOrNull<DeletionWake>())
            assertNull(app.koin.getOrNull<SharedCopiesNotice>())
        } finally {
            app.close()
        }
    }

    @Test
    fun the_platform_module_binds_the_ios_thumbnail_encoder() {
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<IosThumbnailEncoder>(app.koin.get<ThumbnailEncoder>())
        } finally {
            app.close()
        }
    }

    /**
     * The real camera is bound — the session falls back to one that says it is unavailable, so a
     * missing binding would otherwise ship as a camera that never works with nothing complaining.
     */
    @Test
    fun the_platform_module_binds_the_ios_camera() {
        val app = koinApplication { modules(platformModule()) }
        try {
            assertIs<IosCameraController>(app.koin.get<CameraController>())
        } finally {
            app.close()
        }
    }

    @Test
    fun the_platform_module_binds_a_context_for_the_image_loader() {
        // The session builds its image loader only if this resolves, and falls back to no loader —
        // no thumbnails at all — if it does not. That fallback exists for host tests, which cannot
        // produce a platform context; this is what keeps it from quietly becoming production's
        // behaviour too.
        val app = koinApplication { modules(platformModule()) }
        try {
            assertNotNull(app.koin.get<PlatformContext>())
        } finally {
            app.close()
        }
    }
}
