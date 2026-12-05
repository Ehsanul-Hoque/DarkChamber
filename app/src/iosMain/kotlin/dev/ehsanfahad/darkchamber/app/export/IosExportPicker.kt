package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.app.picker.awaitDocumentPick
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.darwin.NSObject

/**
 * iOS's document picker as the [ExportPicker] seam: the user picks a **folder**, for one file or many,
 * and the app writes each file into it ([iosFolderDestination]).
 *
 * Not the export picker (`forExportingURLs`): that one needs the file to exist already, at a URL of
 * ours — a plaintext copy staged in our container, which is the one thing an export must never make.
 * A picked folder is reached through a **security-scoped** URL; access starts when it is picked and
 * ends when the destination is closed, so the folder is reachable for this export only.
 *
 * Presented in our own window, so the app never backgrounds and no handoff is needed (as the import
 * pickers). The picker and the scoped write can only be checked on an iPhone.
 */
class IosExportPicker(
    private val presenter: () -> UIViewController?,
) : ExportPicker {
    /** The picker holds its delegate weakly; these keep each one alive until it answers. */
    private val activeDelegates = mutableSetOf<NSObject>()

    override suspend fun pickDestination(items: List<ExportItem>): ExportDestination? {
        if (items.isEmpty()) return null
        val host = presenter() ?: error("no view controller to present the picker from")
        val controller = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFolder))
        controller.allowsMultipleSelection = false
        // A cancelled picker answers no folder, and so does this.
        return host.awaitDocumentPick(controller, activeDelegates).firstOrNull()?.let(::destinationIn)
    }
}

/**
 * The picked [folder] as a destination, holding its security-scoped access until the destination is
 * closed — or `null`, with the access handed straight back, when the URL names no path.
 */
private fun destinationIn(folder: NSURL): ExportDestination? {
    val scoped = folder.startAccessingSecurityScopedResource()
    val path = folder.path
    if (path == null && scoped) folder.stopAccessingSecurityScopedResource()
    return path?.let { iosFolderDestination(it) { if (scoped) folder.stopAccessingSecurityScopedResource() } }
}
