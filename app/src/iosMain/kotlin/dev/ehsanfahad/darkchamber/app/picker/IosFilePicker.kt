package dev.ehsanfahad.darkchamber.app.picker

import dev.ehsanfahad.darkchamber.feature.vault.api.FilePicker
import dev.ehsanfahad.darkchamber.feature.vault.api.PickedFile
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

/**
 * iOS's document picker as the [FilePicker] seam.
 *
 * Opened **in place** rather than `asCopy`: a copy would put a second plaintext copy of the file in
 * our container before we ever encrypt it. Reading the original instead means holding a
 * security-scoped resource, which [PickedFile.close] hands back.
 */
@OptIn(ExperimentalForeignApi::class)
class IosFilePicker(
    private val presenter: () -> UIViewController?,
) : FilePicker {
    /**
     * Strong references to the delegates of presentations still in flight — the picker holds its
     * delegate weakly, so without these a pick could suspend for ever (see [awaitDocumentPick]).
     */
    private val activeDelegates = mutableSetOf<NSObject>()

    override suspend fun pickFiles(): List<PickedFile> {
        val host = presenter() ?: error("no view controller to present the picker from")

        val controller = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem))
        controller.allowsMultipleSelection = true
        val urls = host.awaitDocumentPick(controller, activeDelegates)

        // A URL we cannot open is dropped rather than failing the pick: one odd file among twenty
        // must not cost the user the other nineteen. Its scoped access is handed straight back.
        return urls.mapNotNull { url ->
            val scoped = url.startAccessingSecurityScopedResource()
            val path = url.path
            if (path == null) {
                if (scoped) url.stopAccessingSecurityScopedResource()
                null
            } else {
                IosPickedFile(url = url, path = path, scoped = scoped)
            }
        }
    }
}
