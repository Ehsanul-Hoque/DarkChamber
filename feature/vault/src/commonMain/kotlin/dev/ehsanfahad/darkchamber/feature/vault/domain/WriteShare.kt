package dev.ehsanfahad.darkchamber.feature.vault.domain

import dev.ehsanfahad.darkchamber.core.model.NotSavedKind
import dev.ehsanfahad.darkchamber.core.model.NotSavedReason
import dev.ehsanfahad.darkchamber.core.model.NotSavedReporter
import dev.ehsanfahad.darkchamber.feature.vault.api.PendingShare
import kotlin.coroutines.CoroutineContext

/** How writing a share's copies ended, with the write's counts. */
internal sealed interface ShareWritten {
    val result: ExportResult

    /** Every planned copy was written: the share may be handed to another app. */
    data class Ready(
        override val result: ExportResult,
    ) : ShareWritten

    /** Not every copy was written, so the share was given up: its copies are deleted, nothing was handed over. */
    data class Discarded(
        override val result: ExportResult,
    ) : ShareWritten
}

/**
 * Writes one share's copies — for Share or Open in… — through the export's own write ([WriteExport]): each item read
 * whole through the vault, which checks every chunk and the whole file, and cleaned on the way by its plan or left as
 * stored, exactly as Save to… writes it.
 *
 * **All or nothing.** A share is handed over only when every planned copy was written. Any other ending — a copy that
 * failed its check or did not fit, a stop, a lock, the screen going — gives the whole share up and deletes the copies
 * already written: half of what the user chose to send is not what they asked for, and a copy no app will be handed
 * has no reason to exist.
 *
 * **What a lock leaves to tell.** The export's write reports, for the next unlock, what a lock or the screen going
 * left unfinished. A share told that way would undercount (the copies already written are given up too) and call
 * itself an export, so those reports are taken in here and become one: the share, with the files it planned.
 */
internal class WriteShare(
    private val items: VaultItems,
    private val notSaved: NotSavedReporter,
    private val ioContext: CoroutineContext,
) {
    suspend operator fun invoke(
        entries: List<ExportEntry>,
        share: PendingShare,
        userStopped: () -> Boolean,
        onProgress: (ExportProgress) -> Unit = {},
    ): ShareWritten {
        var written: ShareWritten? = null
        var lockLeftSomething = false
        val taken = NotSavedReporter { _, _, _ -> lockLeftSomething = true }
        try {
            val result = WriteExport(items, taken, ioContext)(entries, share, userStopped, onProgress)
            val complete = entries.isNotEmpty() && result.exported == entries.size
            written = if (complete) ShareWritten.Ready(result) else ShareWritten.Discarded(result)
        } finally {
            // Every way out but a complete write gives the share up — the screen's job ending included.
            if (written !is ShareWritten.Ready) share.discard()
            if (lockLeftSomething) notSaved.report(NotSavedKind.Share, NotSavedReason.Locked, entries.size)
        }
        return written
    }
}
