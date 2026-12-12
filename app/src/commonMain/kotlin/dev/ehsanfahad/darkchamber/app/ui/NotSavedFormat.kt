package dev.ehsanfahad.darkchamber.app.ui

import dev.ehsanfahad.darkchamber.app.resources.Res
import dev.ehsanfahad.darkchamber.app.resources.not_saved_could_not_save_both
import dev.ehsanfahad.darkchamber.app.resources.not_saved_could_not_save_photos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_could_not_save_videos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_export_could_not_save
import dev.ehsanfahad.darkchamber.app.resources.not_saved_export_could_not_verify
import dev.ehsanfahad.darkchamber.app.resources.not_saved_export_locked
import dev.ehsanfahad.darkchamber.app.resources.not_saved_export_out_of_space
import dev.ehsanfahad.darkchamber.app.resources.not_saved_locked_both
import dev.ehsanfahad.darkchamber.app.resources.not_saved_locked_photos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_locked_videos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_out_of_space_both
import dev.ehsanfahad.darkchamber.app.resources.not_saved_out_of_space_photos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_out_of_space_videos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_photos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_saved_unfiled_both
import dev.ehsanfahad.darkchamber.app.resources.not_saved_saved_unfiled_photos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_saved_unfiled_videos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_share_locked
import dev.ehsanfahad.darkchamber.app.resources.not_saved_too_short_both
import dev.ehsanfahad.darkchamber.app.resources.not_saved_too_short_photos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_too_short_videos
import dev.ehsanfahad.darkchamber.app.resources.not_saved_videos
import dev.ehsanfahad.darkchamber.app.root.NotSavedSummary
import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.core.model.NotSavedKind
import dev.ehsanfahad.darkchamber.core.model.NotSavedReason
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource

/**
 * The notice's lines, one per reason, in a fixed order. Each names the cause its reason stands for
 * and no other (hard rule 6): the lock, because the code knows a lock abandoned it; a full disk, only
 * because the platform said so at the write; nothing at all for a failure the code cannot explain.
 *
 * What it never says is what or where: no name, no album, because the notice is told after a lock
 * from a record that may hold nothing but counts.
 *
 * Each line is a whole sentence: photos only, videos only (each a plural on its own count), or both —
 * where the verb follows the two together, so it is always plural and each count is its own counted
 * phrase. Nothing is glued from pieces, so a translation can agree its words however its grammar asks.
 *
 * The camera's lines come first, then an export's: files leaving for a folder the user chose are told
 * in sentences of their own, never joined with the photos and videos arriving. A share a lock stopped
 * comes last, in one line with no count: a share is all or nothing. A reason that does not fit its kind
 * (a failed check for a photo, a short recording for an export, anything but a lock for a share) has no
 * true sentence and shows none.
 */
internal fun notSavedLines(summary: NotSavedSummary): List<Copy> =
    captureLines(summary) + exportLines(summary) + shareLines(summary)

private fun shareLines(summary: NotSavedSummary): List<Copy> =
    if (summary.count(NotSavedKind.Share, NotSavedReason.Locked) > 0) {
        listOf(Copy.Text(Res.string.not_saved_share_locked))
    } else {
        emptyList()
    }

private fun captureLines(summary: NotSavedSummary): List<Copy> =
    NotSavedReason.entries.mapNotNull { reason ->
        val photos = summary.count(NotSavedKind.Photo, reason)
        val videos = summary.count(NotSavedKind.Video, reason)
        val line = reason.captureLine() ?: return@mapNotNull null
        when {
            photos > 0 && videos > 0 -> {
                Copy.Text(
                    line.both,
                    listOf(
                        counted(Res.plurals.not_saved_photos, photos),
                        counted(Res.plurals.not_saved_videos, videos),
                    ),
                )
            }

            photos > 0 -> {
                counted(line.photos, photos)
            }

            videos > 0 -> {
                counted(line.videos, videos)
            }

            else -> {
                null
            }
        }
    }

/** A reason's three sentences: photos only, videos only, and both. */
private class ReasonLine(
    val photos: PluralStringResource,
    val videos: PluralStringResource,
    val both: StringResource,
)

/**
 * An export's line for each reason it can be reported with, each a plural on the count of files. None
 * says the files were exported or that nothing was left: deleting a file the export had started can
 * fail, and "wasn't finished" stays true when it does.
 */
private fun exportLines(summary: NotSavedSummary): List<Copy> =
    NotSavedReason.entries.mapNotNull { reason ->
        val files = summary.count(NotSavedKind.Export, reason)
        val line = reason.exportLine()
        if (files > 0 && line != null) counted(line, files) else null
    }

private fun NotSavedReason.exportLine(): PluralStringResource? =
    when (this) {
        NotSavedReason.Locked -> Res.plurals.not_saved_export_locked
        NotSavedReason.OutOfSpace -> Res.plurals.not_saved_export_out_of_space
        NotSavedReason.CouldNotSave -> Res.plurals.not_saved_export_could_not_save
        NotSavedReason.CouldNotVerify -> Res.plurals.not_saved_export_could_not_verify
        NotSavedReason.TooShort, NotSavedReason.SavedUnfiled -> null
    }

/** The camera's three sentences for each reason it can be reported with; none for a failed check. */
private fun NotSavedReason.captureLine(): ReasonLine? =
    when (this) {
        NotSavedReason.Locked -> {
            ReasonLine(
                Res.plurals.not_saved_locked_photos,
                Res.plurals.not_saved_locked_videos,
                Res.string.not_saved_locked_both,
            )
        }

        NotSavedReason.OutOfSpace -> {
            ReasonLine(
                Res.plurals.not_saved_out_of_space_photos,
                Res.plurals.not_saved_out_of_space_videos,
                Res.string.not_saved_out_of_space_both,
            )
        }

        NotSavedReason.TooShort -> {
            ReasonLine(
                Res.plurals.not_saved_too_short_photos,
                Res.plurals.not_saved_too_short_videos,
                Res.string.not_saved_too_short_both,
            )
        }

        NotSavedReason.CouldNotSave -> {
            ReasonLine(
                Res.plurals.not_saved_could_not_save_photos,
                Res.plurals.not_saved_could_not_save_videos,
                Res.string.not_saved_could_not_save_both,
            )
        }

        NotSavedReason.SavedUnfiled -> {
            ReasonLine(
                Res.plurals.not_saved_saved_unfiled_photos,
                Res.plurals.not_saved_saved_unfiled_videos,
                Res.string.not_saved_saved_unfiled_both,
            )
        }

        NotSavedReason.CouldNotVerify -> {
            null
        }
    }

/** A plural on [count] that prints it. */
private fun counted(
    resource: PluralStringResource,
    count: Int,
): Copy = Copy.Plural(resource, count, listOf(Copy.Number(count.toLong())))
