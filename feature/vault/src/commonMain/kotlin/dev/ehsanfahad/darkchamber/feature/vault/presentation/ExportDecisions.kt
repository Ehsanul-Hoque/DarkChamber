package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState

/*
 * What the export dialog shows and offers, decided from its state — each a function a test reads, none in a composable.
 */

/** Whether Save to… can be pressed: every file checked, and at least one to write with the choices as they are. */
internal fun ExportState.Asking.canSave(): Boolean = !checking && toExport > 0

/** Whether the dialog offers Share: wherever something can be handed to another app, for one file or many. */
internal fun ExportState.Asking.offersShare(): Boolean = handsOff

/**
 * Whether the dialog offers Open in…: one file, opened in one app — so only when exactly one was selected (a second
 * whose name would not open still counts as selected).
 */
internal fun ExportState.Asking.offersOpenIn(): Boolean = handsOff && files == 1

/** Whether the dialog asks how long a share's copies are kept: where the platform keeps them for that long. */
internal fun ExportState.Asking.showsKeepChoice(): Boolean = handsOff && keepChoice

/**
 * Whether the dialog says an earlier share's copies will be kept to the same time: they are kept now, and this share's
 * time is chosen (where the platform keeps copies only while its sheet is up, nothing earlier waits on this one).
 */
internal fun ExportState.Asking.showsEarlierKept(): Boolean = showsKeepChoice() && earlierKept

/** One of the dialog's buttons. */
internal enum class ExportAction { OpenIn, Share, SaveTo, Cancel }

/**
 * The dialog's buttons, in reading order. Save to… alone: Cancel, then Save to…, in a row. With a hand-off, stacked
 * ([stacksActions]) with the first action on top — Open in… when the dialog opened for it, else Save to… — then the
 * others, Open in… only where offered, and Cancel last.
 */
internal fun ExportState.Asking.actions(): List<ExportAction> {
    if (!stacksActions()) return listOf(ExportAction.Cancel, ExportAction.SaveTo)
    val openIn = ExportAction.OpenIn.takeIf { offersOpenIn() }
    val leading =
        if (openInFirst && openIn != null) {
            listOf(openIn, ExportAction.Share, ExportAction.SaveTo)
        } else {
            listOfNotNull(ExportAction.SaveTo, ExportAction.Share, openIn)
        }
    return leading + ExportAction.Cancel
}

/** Whether the buttons stack, one per line: three or four never fit a phone's row at every font size. */
internal fun ExportState.Asking.stacksActions(): Boolean = offersShare()

/** Whether the dialog lists what was found: only while the cleaning is on — off, nothing is removed. */
internal fun ExportState.Asking.showsFound(): Boolean = removeDetails

/**
 * Whether the dialog offers to skip or export the files that could not be cleaned: only with the cleaning on, and
 * only when there are some to choose for.
 */
internal fun ExportState.Asking.offersChoice(): Boolean = removeDetails && couldNotClean > 0

/** What the Found list's place shows once the cleaning is on. */
internal enum class FoundShows {
    /** How far the check has got. */
    Checking,

    /** "Found:" and the kinds of detail. */
    Details,

    /** That the files checked held nothing to remove. */
    NothingFound,

    /** Nothing: no file could be checked, and the as-stored and couldn't-be-cleaned lines already say why. */
    Nothing,
}

/**
 * What the Found list's place shows for this dialog. "Nothing to remove" is said only of files that were checked: a
 * selection the check could clean none of shows nothing there.
 */
internal fun ExportState.Asking.foundShows(): FoundShows =
    when {
        checking -> FoundShows.Checking
        found.isNotEmpty() -> FoundShows.Details
        cleanable > 0 -> FoundShows.NothingFound
        else -> FoundShows.Nothing
    }
