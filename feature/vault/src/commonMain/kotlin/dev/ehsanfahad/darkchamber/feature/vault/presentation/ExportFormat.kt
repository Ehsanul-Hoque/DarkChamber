package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDetail
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.resources.Res
import dev.ehsanfahad.darkchamber.feature.vault.resources.cancel
import dev.ehsanfahad.darkchamber.feature.vault.resources.done
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_action
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_as_stored_it
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_as_stored_them
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_checking
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_checking_one
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_could_not_clean
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_could_not_clean_one
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_details_kept
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_exported
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_exporting
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_exporting_one
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_finished
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_found
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_found_camera
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_found_date
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_found_extra_images
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_found_location
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_found_other
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_found_owner
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_found_software
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_keep_exporting
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_keep_open
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_leaves_vault
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_names_kept
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_needs_update
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_needs_update_one
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_none_exported
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_not_cleaned
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_not_cleaned_one
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_not_exported_needs_update
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_not_finished
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_not_verified
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_nothing_found
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_open_in
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_out_of_space
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_remove_details
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_save_to
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_share
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_skip_it
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_skip_them
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_skipped
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_stop
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_stop_confirm
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_stop_explanation
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_stop_question
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_stopped
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_stopping
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_title_files
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_title_one
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_unreadable
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_unreadable_one
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_unverified
import dev.ehsanfahad.darkchamber.feature.vault.resources.export_unverified_one
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_earlier_kept
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_explains_kept
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_explains_sheet
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_keep_going
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_keep_heading
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_keep_minutes
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_keep_open
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_leaves
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_locks
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_no_room
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_no_space
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_not_picked
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_not_verified
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_nothing_handed
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_nothing_shared
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_open_in_no_return
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_preparing
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_preparing_one
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_stop_confirm
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_stop_explanation
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_stop_question
import dev.ehsanfahad.darkchamber.feature.vault.resources.share_stopped
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Duration

/**
 * The export's lines: its dialog, its progress and stop, and its result. Each function decides which line a
 * state calls for and returns it as [Copy]; the words are in this module's `strings.xml`.
 *
 * Every line is written from the failure path (hard rule 6): the cleaning removes the kinds of detail it lists,
 * never "everything"; a file that leaves is no longer the vault's to protect; a failed check says the file may
 * have changed, never why. A sentence about the one file of a one-file export ("This file…") is its own line,
 * chosen here; a plural is used only where the count is printed.
 *
 * detekt's function count is suppressed, as on `AppFormat`: one function per line is the point of the object —
 * every line of the export in one place a test reads — and splitting it to meet a count would scatter its words.
 */
@Suppress("TooManyFunctions")
internal object ExportFormat {
    /** The dialog's title: the one item's name, untouched, or how many files. */
    fun title(
        count: Int,
        onlyName: String?,
    ): Copy =
        if (onlyName != null) {
            line(Res.string.export_title_one, Copy.Verbatim(onlyName))
        } else {
            counted(Res.plurals.export_title_files, count)
        }

    /** The button that starts an export, in the viewer's bar and the selection bar. */
    fun exportAction(): Copy = line(Res.string.export_action)

    /**
     * The dialog's counted lines, in order, for what [asking] says — each only where there are some. With the
     * cleaning on: the files left as stored, those that could not be cleaned, those that failed their check, those a
     * newer version of the app saved, those that could not be read. With it off, every file read leaves as stored,
     * so the first two give way to the line saying the details go with the export.
     */
    fun dialogNotes(asking: ExportState.Asking): List<Copy> {
        val files = asking.files
        val leaving =
            if (asking.removeDetails) {
                listOfNotNull(notCleaned(asking.notCleaned, files), couldNotClean(asking.couldNotClean, files))
            } else {
                listOf(detailsKept())
            }
        val left =
            listOfNotNull(
                unverifiedBefore(asking.unverified, files),
                needsUpdateBefore(asking.needsUpdate, files),
                unreadableBefore(asking.unreadable, files),
            )
        return leaving + left
    }

    fun removeDetails(): Copy = line(Res.string.export_remove_details)

    fun found(): Copy = line(Res.string.export_found)

    /** A kind of detail the plans found. */
    fun category(category: ExportDetail): Copy =
        line(
            when (category) {
                ExportDetail.Location -> Res.string.export_found_location
                ExportDetail.CameraMakeModel -> Res.string.export_found_camera
                ExportDetail.DateTaken -> Res.string.export_found_date
                ExportDetail.Software -> Res.string.export_found_software
                ExportDetail.OwnerSerial -> Res.string.export_found_owner
                ExportDetail.ExtraImages -> Res.string.export_found_extra_images
                ExportDetail.Other -> Res.string.export_found_other
            },
        )

    fun nothingFound(): Copy = line(Res.string.export_nothing_found)

    /** "[planned] of [total]" while the files are checked; the one file of a one-file export by itself. */
    fun checking(
        planned: Int,
        total: Int,
    ): Copy =
        if (total == 1) {
            line(Res.string.export_checking_one)
        } else {
            Copy.Plural(Res.plurals.export_checking, total, listOf(number(planned), number(total)))
        }

    /** [count] of the [files] being exported leave as stored, being of a kind that is not cleaned; `null` for none. */
    fun notCleaned(
        count: Int,
        files: Int,
    ): Copy? = forFiles(count, files, Res.string.export_not_cleaned_one, Res.plurals.export_not_cleaned)

    /** [count] of the [files] are of a kind that is cleaned but could not be; `null` for none. Names no cause. */
    fun couldNotClean(
        count: Int,
        files: Int,
    ): Copy? = forFiles(count, files, Res.string.export_could_not_clean_one, Res.plurals.export_could_not_clean)

    /** Leaving out the [count] files that could not be cleaned — the default. */
    fun skipUncleanable(count: Int): Copy =
        line(if (count == 1) Res.string.export_skip_it else Res.string.export_skip_them)

    /** Exporting them with their details: a choice the user makes, never a fallback. */
    fun exportUncleanable(count: Int): Copy =
        line(if (count == 1) Res.string.export_as_stored_it else Res.string.export_as_stored_them)

    /** [count] of the [files] failed their check while being planned; `null` for none. */
    fun unverifiedBefore(
        count: Int,
        files: Int,
    ): Copy? = forFiles(count, files, Res.string.export_unverified_one, Res.plurals.export_unverified)

    /** [count] of the [files] could not be read while being planned; `null` for none. Names no cause. */
    fun unreadableBefore(
        count: Int,
        files: Int,
    ): Copy? = forFiles(count, files, Res.string.export_unreadable_one, Res.plurals.export_unreadable)

    /** [count] of the [files] were saved by a newer version of the app, which this one cannot read; `null` for none. */
    fun needsUpdateBefore(
        count: Int,
        files: Int,
    ): Copy? = forFiles(count, files, Res.string.export_needs_update_one, Res.plurals.export_needs_update)

    fun detailsKept(): Copy = line(Res.string.export_details_kept)

    fun leavesVault(): Copy = line(Res.string.export_leaves_vault)

    fun namesKept(): Copy = line(Res.string.export_names_kept)

    /** Under the progress: what leaving does — stops the export, or, for a share, stops it with nothing shared. */
    fun keepOpen(writing: ExportState.Writing): Copy =
        line(if (writing.handOff != null) Res.string.share_keep_open else Res.string.export_keep_open)

    fun cancel(): Copy = line(Res.string.cancel)

    fun saveTo(): Copy = line(Res.string.export_save_to)

    fun share(): Copy = line(Res.string.export_share)

    fun openIn(): Copy = line(Res.string.export_open_in)

    fun keepHeading(): Copy = line(Res.string.share_keep_heading)

    /** One choice of how long a share's copies are kept, in whole minutes. */
    fun keepOption(keep: Duration): Copy = counted(Res.plurals.share_keep_minutes, keep.inWholeMinutes.toInt())

    /**
     * What a share does, under its buttons: how long the copies are kept — the time chosen where the platform keeps
     * them that long, else until the share sheet closes — that the vault locks at the pick, that the app picked keeps
     * what it gets, and, where Open in… is offered, that changes there don't come back.
     */
    fun shareNotes(asking: ExportState.Asking): List<Copy> {
        val kept =
            if (asking.showsKeepChoice()) {
                line(Res.string.share_explains_kept, keepOption(asking.keep))
            } else {
                line(Res.string.share_explains_sheet)
            }
        val earlier = earlierKept().takeIf { asking.showsEarlierKept() }
        val openIn = line(Res.string.share_open_in_no_return).takeIf { asking.offersOpenIn() }
        return listOfNotNull(kept, earlier, line(Res.string.share_locks), line(Res.string.share_leaves), openIn)
    }

    /** That an earlier share's copies are kept to the later of its time and this share's. */
    fun earlierKept(): Copy = line(Res.string.share_earlier_kept)

    /** That the copies would not fit, so nothing was written; `null` unless a share found it so. */
    fun noRoom(asking: ExportState.Asking): Copy? = line(Res.string.share_no_room).takeIf { asking.noRoom }

    /**
     * Which file is being written, of how many; the one file of a one-file export by itself. A share's copies are
     * "prepared": nothing has left yet.
     */
    fun exporting(progress: ExportState.Writing): Copy {
        val share = progress.handOff != null
        return if (progress.files == 1) {
            line(if (share) Res.string.share_preparing_one else Res.string.export_exporting_one)
        } else {
            Copy.Plural(
                if (share) Res.plurals.share_preparing else Res.plurals.export_exporting,
                progress.files,
                listOf(number(progress.file), number(progress.files)),
            )
        }
    }

    fun stop(): Copy = line(Res.string.export_stop)

    fun stopping(): Copy = line(Res.string.export_stopping)

    fun stopQuestion(writing: ExportState.Writing): Copy =
        line(if (writing.handOff != null) Res.string.share_stop_question else Res.string.export_stop_question)

    /**
     * What a stop certainly does: the file being written is not finished — not "deleted", the place may refuse. A
     * share's stop hands nothing over, and that is all it says.
     */
    fun stopExplanation(writing: ExportState.Writing): Copy =
        line(if (writing.handOff != null) Res.string.share_stop_explanation else Res.string.export_stop_explanation)

    fun stopConfirm(writing: ExportState.Writing): Copy =
        line(if (writing.handOff != null) Res.string.share_stop_confirm else Res.string.export_stop_confirm)

    fun keepExporting(writing: ExportState.Writing): Copy =
        line(if (writing.handOff != null) Res.string.share_keep_going else Res.string.export_keep_exporting)

    /**
     * Stopped when a stop left files unfinished; finished when every file was tried, whatever came of each. A share
     * with a result handed nothing over: "Nothing shared", whatever the cause.
     */
    fun resultTitle(result: ExportState.Done): Copy =
        line(
            when {
                result.handOff != null -> Res.string.share_nothing_shared
                result.notFinished > 0 -> Res.string.export_stopped
                else -> Res.string.export_finished
            },
        )

    /**
     * What came of the export, a line per kind of outcome in a fixed order: how many were exported (always said,
     * "no files" included), then each kind that was not, only where there were some. A share's are its own.
     */
    fun resultLines(result: ExportState.Done): List<Copy> {
        if (result.handOff != null) return shareResultLines(result)
        val exported =
            if (result.exported == 0) {
                line(Res.string.export_none_exported)
            } else {
                counted(Res.plurals.export_exported, result.exported)
            }
        val notExported =
            listOf(
                Res.plurals.export_skipped to result.skipped,
                Res.plurals.export_not_verified to result.unverified,
                Res.plurals.export_not_exported_needs_update to result.needsUpdate,
                Res.plurals.export_out_of_space to result.outOfSpace,
                Res.plurals.export_failed to result.couldNotExport,
                Res.plurals.export_not_finished to result.notFinished,
            ).filter { (_, count) -> count > 0 }
                .map { (resource, count) -> counted(resource, count) }
        return listOf(exported) + notExported
    }

    /**
     * A share that handed nothing over: its cause — no app picked, a stop, or each failure met, counted — then that
     * nothing was handed over, which is true whatever happened to the copies.
     */
    private fun shareResultLines(result: ExportState.Done): List<Copy> {
        val causes =
            when {
                result.nothingPicked -> {
                    listOf(line(Res.string.share_not_picked))
                }

                result.notFinished > 0 -> {
                    listOf(line(Res.string.share_stopped))
                }

                else -> {
                    listOfNotNull(
                        counted(Res.plurals.share_not_verified, result.unverified).takeIf { result.unverified > 0 },
                        line(Res.string.share_no_space).takeIf { result.outOfSpace > 0 },
                        counted(Res.plurals.share_failed, result.couldNotExport).takeIf { result.couldNotExport > 0 },
                    )
                }
            }
        return causes + line(Res.string.share_nothing_handed)
    }

    fun done(): Copy = line(Res.string.done)

    /**
     * A line about [count] of the [files] being exported: none says nothing; the one file of a one-file export
     * is [one]; otherwise [counted], printing the count.
     */
    private fun forFiles(
        count: Int,
        files: Int,
        one: StringResource,
        counted: PluralStringResource,
    ): Copy? =
        when {
            count == 0 -> null
            files == 1 -> line(one)
            else -> counted(counted, count)
        }

    private fun line(
        resource: StringResource,
        vararg args: Copy,
    ): Copy = Copy.Text(resource, args.toList())

    /** A plural whose only argument is its own count, printed. */
    private fun counted(
        resource: PluralStringResource,
        count: Int,
    ): Copy = Copy.Plural(resource, count, listOf(number(count)))

    private fun number(value: Int): Copy = Copy.Number(value.toLong())
}
