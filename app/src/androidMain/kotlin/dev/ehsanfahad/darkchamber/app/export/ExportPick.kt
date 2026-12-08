package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem

/** Which of Android's pickers an export asks with. */
internal sealed interface ExportPick {
    /** Save one file: the system's save dialog, opened on the file's own name and type. */
    data class SaveAs(
        val name: String,
        val mime: String,
    ) : ExportPick {
        override fun toString(): String = "SaveAs(mime=$mime)"
    }

    /** Choose a folder for several files. */
    data object Folder : ExportPick
}

/**
 * The picker for [items], or `null` when there is nothing to export. One file gets the save dialog —
 * the user sees the name that will leave, may change it, and may save into Download's root, which the
 * folder picker cannot select on Android 11 and later. Several get the folder picker.
 */
internal fun exportPick(items: List<ExportItem>): ExportPick? =
    when (items.size) {
        0 -> null
        1 -> ExportPick.SaveAs(items.single().name, items.single().mime)
        else -> ExportPick.Folder
    }

/**
 * The type a document is created with: the stored one, or plain bytes when the vault never learnt
 * one. An empty type makes the save dialog refuse; a guessed one would let the provider add an
 * extension the name never had.
 */
internal fun documentMime(mime: String): String = mime.ifBlank { PLAIN_BYTES }

private const val PLAIN_BYTES = "application/octet-stream"
