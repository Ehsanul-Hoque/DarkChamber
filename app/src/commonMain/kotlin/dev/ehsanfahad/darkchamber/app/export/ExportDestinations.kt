package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.storage.isOutOfSpace
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlinx.io.RawSink

/**
 * A failed export write as the platform reported it: [VaultError.Storage.Full] only when the platform
 * itself said it ran out of space (an errno on Android, its own words on iOS — never a message we
 * guessed at), else [VaultError.Io] carrying what happened.
 */
internal fun exportFailure(error: Throwable): VaultError =
    if (isOutOfSpace(error)) VaultError.Storage.Full else VaultError.Io(error)

/**
 * A destination that is one file the user already named — Android's save-as. It can be created once:
 * a second item has nowhere to go, and is refused rather than written over the first.
 */
internal class OneFileDestination(
    private val open: () -> Outcome<ExportFile>,
    private val release: () -> Unit = {},
    private val discardUnused: () -> Boolean = { false },
) : ExportDestination {
    private var used = false

    override fun create(item: ExportItem): Outcome<ExportFile> {
        if (used) return Outcome.Err(VaultError.Io(IllegalStateException("a save-as destination holds one file")))
        used = true
        return open()
    }

    override fun failureOf(error: Throwable): VaultError = exportFailure(error)

    /**
     * Releases the grant — and first deletes the file if the export never opened it: Android's save
     * dialog creates it, empty, the moment the user picks, so an export that ended before writing (a
     * lock straight after the pick) would otherwise leave an empty file in the user's folder.
     */
    @Suppress("TooGenericExceptionCaught") // Closing never throws; an empty file left behind is the worst case.
    override fun close() {
        if (!used) {
            try {
                discardUnused()
            } catch (_: Exception) {
                // Nothing more to do: the file is empty, and the export is over either way.
            }
        }
        release()
    }
}

/**
 * A destination that is a folder: each item becomes a new file there, under its stored name and
 * type, unchanged. A name already taken is the platform's to settle.
 */
internal class FolderDestination(
    private val createFile: (name: String, mime: String) -> Outcome<ExportFile>,
    private val release: () -> Unit = {},
) : ExportDestination {
    override fun create(item: ExportItem): Outcome<ExportFile> = createFile(item.name, item.mime)

    override fun failureOf(error: Throwable): VaultError = exportFailure(error)

    override fun close() = release()
}

/**
 * A created file: its open sink, and how to delete it. Deleting closes the sink first — a provider may
 * refuse to delete a file still open — and goes ahead when the close fails, since leaving the partial
 * file would be worse. Whatever the platform throws reads as "not deleted".
 */
internal class OpenedExportFile(
    override val sink: RawSink,
    private val deleteFile: () -> Boolean,
) : ExportFile {
    @Suppress("TooGenericExceptionCaught") // The seam promises never to throw; any platform failure is a "no".
    override fun delete(): Boolean {
        try {
            sink.close()
        } catch (_: Exception) {
            // Already closed, or the close itself failed: the delete is what matters now.
        }
        return try {
            deleteFile()
        } catch (_: Exception) {
            false
        }
    }
}
