package dev.ehsanfahad.darkchamber.feature.vault.api

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlinx.io.RawSink

/**
 * The platform seam for choosing where an export goes — Android's Storage Access Framework, iOS's
 * document picker. The implementations live in the app module, which owns the platform host, as the
 * import pickers' do; this module only states the contract.
 *
 * This is the one place the app writes a vault item's plaintext outside the vault, so the grant is
 * as narrow as the platform allows: to the one file, or the one folder, the user just chose, for this
 * export only — never a standing permission kept for later.
 */
interface ExportPicker {
    /**
     * Present the platform's picker for [items] and suspend until the user chooses or cancels.
     *
     * One item asks where to save **that file**, under its name (the user may change it there);
     * several ask for a **folder**. Returns `null` when the user cancels — an ordinary outcome, not
     * an error — and for an empty list, which has nowhere to go. Throws only if the picker itself
     * cannot be shown.
     *
     * The destination holds a platform grant, so the caller must [ExportDestination.close] it once
     * the export ends, however it ends.
     */
    suspend fun pickDestination(items: List<ExportItem>): ExportDestination?
}

/**
 * What an exported file is called and what it is, as the vault stored them. The name is written
 * unchanged into the user's folder — never translated, never cleaned — and is content: never logged
 * (hard rule 4), which is why [toString] leaves it out.
 */
class ExportItem(
    val name: String,
    val mime: String,
) {
    override fun toString(): String = "ExportItem(mime=$mime)"
}

/** Where the user chose to put an export, for as long as the export runs. */
interface ExportDestination : AutoCloseable {
    /**
     * Create the file for [item] and open it for writing.
     *
     * A save-as destination (one item) holds exactly the file the user named, so it can be created
     * once; a folder makes a new file per call and the platform settles a name already taken there.
     * A failure is [VaultError.Storage.Full] when the platform said it ran out of space, else
     * [VaultError.Io] — never an exception.
     */
    fun create(item: ExportItem): Outcome<ExportFile>

    /**
     * What a failure while **writing** one of this destination's files means: [VaultError.Storage.Full]
     * when the platform reported no space left, else [VaultError.Io]. Only the platform can tell —
     * its errors carry the cause in its own form — so the destination decides, never the caller from a
     * message.
     */
    fun failureOf(error: Throwable): VaultError

    /** Releases the grant on the chosen place. Files already written stay. */
    override fun close()
}

/** One file being written into the destination. */
interface ExportFile {
    /** Where its bytes go. The writer closes it when the file is complete. */
    val sink: RawSink

    /**
     * Delete the file — for a write that stopped or failed, so no partial file is left — and say
     * whether it went. Closes [sink] first if the writer has not. Never throws: a refusal is an
     * answer the caller reports, not an error. Deleted is not wiped: flash can keep the blocks.
     */
    fun delete(): Boolean
}
