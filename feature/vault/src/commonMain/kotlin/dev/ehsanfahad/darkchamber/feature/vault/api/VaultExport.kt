package dev.ehsanfahad.darkchamber.feature.vault.api

import com.arkivanov.decompose.value.Value
import kotlin.time.Duration

/**
 * An export, from the screen it was started on until its result is dismissed: the dialog that checks what will
 * leave and what the cleaning removes, the platform's picker, the writing, and the result. **Modal**: while it is
 * on screen it holds that screen, and back belongs to it.
 *
 * Owned by the screen's component and offered by it (`export`), so it lives in that screen's scope: a lock ends it
 * with the unlocked subtree, the file being written is not finished, and what did not finish is reported after
 * the next unlock.
 */
interface VaultExport {
    val state: Value<ExportState>

    /** Whether Share and Open in… can be offered here — whether this screen has an app to hand files to. */
    val handsOff: Boolean get() = false

    /** Turn the cleaning on (the default) or off, for this export only. Ignored outside the dialog. */
    fun setRemoveDetails(on: Boolean)

    /** Export the files that could not be cleaned as they are stored, or skip them (the default). */
    fun setExportUncleanable(on: Boolean)

    /** Save to…: opens the platform's picker once checking has finished and something can leave. */
    fun saveTo()

    /**
     * Share: writes a short-lived copy of each file and offers them to the app the user picks; the vault locks once
     * one is picked. Ignored where sharing is not offered.
     */
    fun share()

    /** Open in…: as [share], for the one file of a one-file export, offered to the apps that can open it. */
    fun openIn()

    /** How long a share's copies are kept after the hand-off: one of [ShareKeep.choices]; anything else is ignored. */
    fun setKeep(keep: Duration)

    /** Close the dialog without exporting, stopping a check still running. Ignored once writing has begun. */
    fun cancel()

    /** Ask whether to stop the writing (Stop, or back). */
    fun requestStop()

    /** Answer the stop question by carrying on. */
    fun keepExporting()

    /** Answer the stop question by stopping: the file being written is not finished; files already saved stay. */
    fun confirmStop()

    /** Close the result. */
    fun dismiss()
}

/** A kind of detail found in the files being cleaned, and removed from them. */
enum class ExportDetail {
    Location,
    CameraMakeModel,
    DateTaken,
    Software,
    OwnerSerial,

    /** Pictures or video after a photo's main picture: a motion photo's clip, a second image. */
    ExtraImages,

    /** Details removed whole without being read one by one. */
    Other,
}

/** Where an export is. Counts, kinds and choices — and, for a one-file export, that file's name. */
sealed interface ExportState {
    /** No export on this screen. */
    data object Closed : ExportState

    /**
     * The dialog: what leaves, what was found, and the choices. While [checking], [checked] of [files] have been
     * looked at and Save to… waits; the counts below are of the files checked so far.
     */
    data class Asking(
        /** How many files were selected. */
        val files: Int,
        /** The one file's name, exactly as stored, when one was selected; `null` for several. */
        val onlyName: String?,
        val checking: Boolean,
        val checked: Int,
        /** What the cleaning will remove, over every file it cleans. */
        val found: Set<ExportDetail>,
        /** Files of a kind that is not cleaned: they leave as stored. */
        val notCleaned: Int,
        /** Files of a cleaned kind that could not be cleaned: skipped unless [exportUncleanable]. */
        val couldNotClean: Int,
        /** Files that failed their check while being looked at: not exported. */
        val unverified: Int,
        /** Files that could not be read, or whose name would not open: not exported. */
        val unreadable: Int,
        val removeDetails: Boolean,
        val exportUncleanable: Boolean,
        /** How many files Save to… would write, with the choices as they are. */
        val toExport: Int,
        /** Files saved by a newer version of the app, which this one cannot read: not exported. */
        val needsUpdate: Int = 0,
        /** Files the check could clean: the ones [found] was gathered from. */
        val cleanable: Int = 0,
        /** Whether Share (and, for one file, Open in…) can be offered here at all. */
        val handsOff: Boolean = false,
        /** Whether the platform lets the user choose how long a share's copies are kept. */
        val keepChoice: Boolean = false,
        /** How long a share's copies are kept after the hand-off. */
        val keep: Duration = ShareKeep.default,
        /** An earlier share's copies were kept when the dialog opened: this share's pick moves them all to one time. */
        val earlierKept: Boolean = false,
        /** Opened to open the file in another app: Open in… is the dialog's first action. */
        val openInFirst: Boolean = false,
        /** A share was asked for and its copies would not fit with room to spare: nothing was written. */
        val noRoom: Boolean = false,
    ) : ExportState {
        // A file's name is decrypted vault content: never into a log line (hard rule 4).
        override fun toString(): String =
            "Asking(files=$files, checking=$checking, checked=$checked, toExport=$toExport)"
    }

    /** The platform's picker is open. */
    data object Picking : ExportState

    /** A share's copies are written and the platform's share sheet or app chooser is open. */
    data object Handing : ExportState

    /** Writing [file] of [files]; [written] of [total] bytes read. */
    data class Writing(
        val file: Int,
        val files: Int,
        val written: Long,
        val total: Long,
        /** The stop question is open. */
        val askingToStop: Boolean = false,
        /** A stop was confirmed and is landing. */
        val stopping: Boolean = false,
        /** The copies of a share or an Open in… being prepared; `null` for Save to…. */
        val handOff: ShareKind? = null,
    ) : ExportState

    /** What came of it: files exported, and each kind that was not. */
    data class Done(
        val exported: Int,
        /** Could not be cleaned, and skipped by the user's choice. */
        val skipped: Int,
        /** Failed their check, before or while being written. */
        val unverified: Int,
        /** The place being saved to ran out of space. */
        val outOfSpace: Int,
        /** Could not be read or written, for no cause the app can name. */
        val couldNotExport: Int,
        /** Left by a stop: the one being written and those not started. */
        val notFinished: Int,
        /** Saved by a newer version of the app: not exported until the app is updated. */
        val needsUpdate: Int = 0,
        /**
         * A share or an Open in… that handed nothing over, `null` for Save to…. A share that was handed over locks
         * the vault, so it has no result here; this one's copies were given up, and [exported] is 0.
         */
        val handOff: ShareKind? = null,
        /** Every copy was written, and no app was picked. */
        val nothingPicked: Boolean = false,
    ) : ExportState
}

/** Which hand-off a share was. */
enum class ShareKind {
    Share,
    OpenIn,
}
