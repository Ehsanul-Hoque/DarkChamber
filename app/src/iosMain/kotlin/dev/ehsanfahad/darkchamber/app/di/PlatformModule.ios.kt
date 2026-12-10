package dev.ehsanfahad.darkchamber.app.di

import coil3.PlatformContext
import dev.ehsanfahad.darkchamber.app.IosVaultRootResolver
import dev.ehsanfahad.darkchamber.app.VaultRootResolver
import dev.ehsanfahad.darkchamber.app.auth.IosBiometricAuthenticator
import dev.ehsanfahad.darkchamber.app.camera.IosCameraController
import dev.ehsanfahad.darkchamber.app.camera.IosFreeSpace
import dev.ehsanfahad.darkchamber.app.export.IosExportPicker
import dev.ehsanfahad.darkchamber.app.image.IosViewerImageDecoder
import dev.ehsanfahad.darkchamber.app.link.IosLinkOpener
import dev.ehsanfahad.darkchamber.app.media.IosScreenDisplay
import dev.ehsanfahad.darkchamber.app.media.IosVaultPlayerFactory
import dev.ehsanfahad.darkchamber.app.pdf.IosPdfRenderer
import dev.ehsanfahad.darkchamber.app.picker.IosFilePicker
import dev.ehsanfahad.darkchamber.app.picker.IosPhotoPicker
import dev.ehsanfahad.darkchamber.app.rootViewController
import dev.ehsanfahad.darkchamber.app.share.IosShareSheet
import dev.ehsanfahad.darkchamber.app.share.ShareSheet
import dev.ehsanfahad.darkchamber.app.system.IosSecretClipboard
import dev.ehsanfahad.darkchamber.app.system.SecretClipboard
import dev.ehsanfahad.darkchamber.app.thumbnail.IosThumbnailEncoder
import dev.ehsanfahad.darkchamber.core.crypto.BiometricAuthenticator
import dev.ehsanfahad.darkchamber.core.crypto.IosSecureKeyStore
import dev.ehsanfahad.darkchamber.core.crypto.SecureKeyStore
import dev.ehsanfahad.darkchamber.core.db.CatalogStore
import dev.ehsanfahad.darkchamber.core.db.DriverFactory
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.model.getOrNull
import dev.ehsanfahad.darkchamber.core.vault.ThumbnailEncoder
import dev.ehsanfahad.darkchamber.feature.camera.api.CameraController
import dev.ehsanfahad.darkchamber.feature.camera.api.FreeSpace
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.FilePicker
import dev.ehsanfahad.darkchamber.feature.vault.api.LinkOpener
import dev.ehsanfahad.darkchamber.feature.vault.api.PhotoPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenDisplay
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPdfRenderer
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPlayerFactory
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerImageDecoder
import kotlinx.io.files.Path
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * iOS composition root. Binds the platform-resolved vault root (from `NSDocumentDirectory`,
 * backup-excluded), the Keychain-backed `SecureKeyStore`, and the catalog opener (real
 * `NativeSqliteDriver` under `<root>/db/catalog.db`).
 */
actual fun platformModule(): Module =
    module {
        single<VaultRootResolver> { IosVaultRootResolver() }
        single<SecureKeyStore> { IosSecureKeyStore() }
        single<BiometricAuthenticator> { IosBiometricAuthenticator() }
        // The vault feature's picker seams, presented from the app's single Compose host. Neither takes
        // a SystemUiHandoff: both present inside our own window, so the app never backgrounds mid-pick
        // the way it does on Android.
        single<FilePicker> { IosFilePicker(::rootViewController) }
        // Where an export goes: a folder the user picks, written into by the app. In our window too.
        single<ExportPicker> { IosExportPicker(::rootViewController) }
        // Share and Open in…: the share sheet, in our window too. No deletion wake and no notice are bound: the
        // copies go as the sheet closes, and the start-up check deletes what a killed app left.
        single<ShareSheet> { IosShareSheet(::rootViewController) }
        // The photo picker needs the vault's wiped-on-lock tmp/ for the one branch where the system
        // hands back a copy instead of the original. Resolved per pick, not at graph construction: the
        // root is created with the vault, and the picker outlives no session anyway.
        single<PhotoPicker> {
            val rootResolver = get<VaultRootResolver>()
            IosPhotoPicker(::rootViewController) { rootResolver.resolve().getOrNull()?.let { Path(it, "tmp") } }
        }
        // The camera feature's seam. Presented inside our own window, like the pickers; the permission
        // alert is a system alert over it, which makes the app inactive rather than backgrounded.
        single<CameraController> { IosCameraController() }
        // What a recording is sized from, read on the vault's own volume.
        single<FreeSpace> { IosFreeSpace() }
        // Coil's context carries nothing on iOS, but the loader still asks for one.
        single<PlatformContext> { PlatformContext.INSTANCE }
        // Decodes a preview during import. Stateless: ImageIO works on the bytes the vault hands it,
        // so unlike the pickers there is no view controller to reach for.
        single<ThumbnailEncoder> { IosThumbnailEncoder() }
        // Decodes an image for the viewer, from memory, with the same ImageIO call as the encoder.
        single<ViewerImageDecoder> { IosViewerImageDecoder() }
        // Plays a video or audio item through its range reader, with AVPlayer.
        single<VaultPlayerFactory> { IosVaultPlayerFactory() }
        // The phone's brightness (put back exactly), the forced orientation and the sleep timer.
        single<ScreenDisplay> { IosScreenDisplay() }
        // Shows a PDF from memory through CoreGraphics. Stateless: each PDF gets its own buffer.
        single<VaultPdfRenderer> { IosPdfRenderer() }
        // Hands a web address the reader confirmed to the browser, through UIApplication.
        single<LinkOpener> { IosLinkOpener() }
        // Local-only and self-expiring; see the implementation for what a plain pasteboard write costs.
        single<SecretClipboard> { IosSecretClipboard() }
        single<CatalogProvider> { CatalogProvider { root -> openCatalog(root) } }
    }

private fun openCatalog(vaultRoot: Path): Outcome<CatalogStore> =
    try {
        val dbPath = Path(Path(vaultRoot, "db"), "catalog.db").toString()
        CatalogStore.create(DriverFactory(dbPath).create())
    } catch (e: Exception) {
        Outcome.Err(VaultError.Db(e))
    }
