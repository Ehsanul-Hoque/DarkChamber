package dev.ehsanfahad.darkchamber.app.export

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import dev.ehsanfahad.darkchamber.app.picker.awaitActivityResult
import dev.ehsanfahad.darkchamber.app.system.SystemUiHandoff
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.model.flatMap
import dev.ehsanfahad.darkchamber.core.model.map
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import kotlinx.io.asSink
import java.io.FileNotFoundException
import java.io.OutputStream

/**
 * Android's Storage Access Framework as the [ExportPicker] seam. One file opens the save dialog
 * (`ACTION_CREATE_DOCUMENT`) on its stored name and type; several open the folder picker
 * (`ACTION_OPEN_DOCUMENT_TREE`) and each file is created there with `DocumentsContract.createDocument`.
 *
 * The grant is **never** made persistable: it lasts as long as the activity that ran the picker, which
 * is longer than an export, and nothing is written there afterwards. Which picker, what type, and what
 * a destination allows are decided in tested functions ([exportPick], [documentMime],
 * [OneFileDestination], [FolderDestination], [OpenedExportFile]); this class is the glue a device run
 * checks.
 */
class AndroidExportPicker(
    private val activity: () -> FragmentActivity?,
    private val handoff: SystemUiHandoff,
) : ExportPicker {
    override suspend fun pickDestination(items: List<ExportItem>): ExportDestination? {
        val pick = exportPick(items) ?: return null
        val host = activity() ?: error("no activity to present the picker from")
        val resolver = host.contentResolver
        // The picker is a separate activity, so it stops ours; without the handoff the on-background
        // lock would end the session before the answer arrives. Released on every path.
        // A cancelled picker answers null, and so does this.
        return when (pick) {
            is ExportPick.SaveAs -> {
                val uri =
                    handoff.during {
                        host.awaitActivityResult(
                            KEY_PREFIX,
                            ActivityResultContracts.CreateDocument(documentMime(pick.mime)),
                            pick.name,
                            // The dialog made the file when the user picked; if no one is waiting for it any more
                            // (the vault locked meanwhile), it would stay in their folder, empty, under the name.
                            onAbandoned = { uri -> uri?.let { resolver.deleteQuietly(it) } },
                        )
                    }
                uri?.let {
                    OneFileDestination(
                        open = { resolver.openForExport(it) },
                        discardUnused = { resolver.deleteQuietly(it) },
                    )
                }
            }

            ExportPick.Folder -> {
                val tree =
                    handoff.during {
                        host.awaitActivityResult(KEY_PREFIX, ActivityResultContracts.OpenDocumentTree(), null)
                    }
                tree?.let {
                    val folder =
                        DocumentsContract.buildDocumentUriUsingTree(
                            it,
                            DocumentsContract.getTreeDocumentId(it),
                        )
                    FolderDestination(createFile = { name, mime -> resolver.createForExport(folder, name, mime) })
                }
            }
        }
    }

    private companion object {
        const val KEY_PREFIX = "darkchamber-export"
    }
}

/** A new document named [name] in [folder], opened for writing; the provider settles a name already taken. */
@Suppress("TooGenericExceptionCaught") // Providers throw what they like; every failure is an Outcome here.
private fun ContentResolver.createForExport(
    folder: Uri,
    name: String,
    mime: String,
): Outcome<ExportFile> {
    val created: Outcome<Uri> =
        try {
            DocumentsContract.createDocument(this, folder, documentMime(mime), name)?.let { Outcome.Ok(it) }
                ?: Outcome.Err(VaultError.Io(FileNotFoundException("the provider created no document")))
        } catch (e: Exception) {
            Outcome.Err(exportFailure(e))
        }
    return created.flatMap { openForExport(it) }
}

/** Opens [uri] for writing; if it cannot be opened, the empty file is deleted so nothing is left. */
@Suppress("TooGenericExceptionCaught") // Providers throw what they like; every failure is an Outcome here.
private fun ContentResolver.openForExport(uri: Uri): Outcome<ExportFile> {
    val opened: Outcome<OutputStream> =
        try {
            openOutputStream(uri, "w")?.let { Outcome.Ok(it) }
                ?: Outcome.Err(VaultError.Io(FileNotFoundException("the provider returned no stream")))
        } catch (e: Exception) {
            Outcome.Err(exportFailure(e))
        }
    if (opened is Outcome.Err) deleteQuietly(uri)
    return opened.map { stream -> OpenedExportFile(stream.asSink()) { DocumentsContract.deleteDocument(this, uri) } }
}

@Suppress("TooGenericExceptionCaught") // A refusal and a throw both mean "not deleted".
private fun ContentResolver.deleteQuietly(uri: Uri): Boolean =
    try {
        DocumentsContract.deleteDocument(this, uri)
    } catch (_: Exception) {
        false
    }
