package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.EEXIST
import platform.posix.O_CREAT
import platform.posix.O_EXCL
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.open
import platform.posix.strerror

/**
 * A folder the app writes an export's files into itself, at [folder] (a file-system path) — iOS's
 * picked folder, inside its security-scoped access, which [release] ends.
 *
 * Each file is first **claimed** with `open(O_CREAT | O_EXCL)`, which fails if the name exists, so no
 * file already there — the user's own, or one this export wrote — is ever written over, and no race
 * between "is it free?" and "make it" can let that happen. A name taken gets the next of
 * [exportFileName]'s numbered names. The claimed file is then written through kotlinx-io, whose
 * failures carry the platform's own words for a full disk, so [exportFailure] can name it.
 */
internal fun iosFolderDestination(
    folder: String,
    release: () -> Unit = {},
): ExportDestination =
    FolderDestination(
        createFile = { name, _ -> createIn(folder, name) },
        release = release,
    )

@Suppress("TooGenericExceptionCaught") // Every failure becomes an Outcome; nothing crosses the seam.
private fun createIn(
    folder: String,
    name: String,
): Outcome<ExportFile> =
    try {
        val claimed =
            firstFreeName(name) { candidate -> claim(Path(folder, candidate).toString()) }
                ?: throw IOException("no free name for the file in the folder")
        val path = Path(folder, claimed)
        val sink =
            try {
                SystemFileSystem.sink(path)
            } catch (e: Exception) {
                // The empty file just claimed must not stay behind when it cannot be opened; a failed
                // delete must not hide why the open failed.
                runCatching { SystemFileSystem.delete(path) }
                throw e
            }
        // A file already gone makes the delete throw, which the file reads as "not deleted".
        Outcome.Ok(
            OpenedExportFile(sink) {
                SystemFileSystem.delete(path)
                true
            },
        )
    } catch (e: Exception) {
        Outcome.Err(exportFailure(e))
    }

/** Creates [path] only if nothing is there: `true` when made, `false` when taken; throws on any other failure. */
@OptIn(ExperimentalForeignApi::class)
private fun claim(path: String): Boolean {
    val descriptor = open(path, O_WRONLY or O_CREAT or O_EXCL, NEW_FILE_MODE)
    if (descriptor >= 0) {
        close(descriptor)
        return true
    }
    val code = errno
    if (code == EEXIST) return false
    // Worded as kotlinx-io words its own failures, so a full disk reads as one (`strerror` is the platform's).
    throw IOException("open failed with errno $code (${strerror(code)?.toKString()})")
}

/** rw-r--r--: the user's own file, as any app's saved file is. */
private const val NEW_FILE_MODE = 0x1A4
