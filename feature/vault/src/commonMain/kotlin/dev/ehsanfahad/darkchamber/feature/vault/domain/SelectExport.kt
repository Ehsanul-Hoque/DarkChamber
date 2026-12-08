package dev.ehsanfahad.darkchamber.feature.vault.domain

import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.scrub.ScrubPlan
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem

/** A selected item as an export sees it: its id, what it is called and holds, and its size as stored. */
internal class ExportCandidate(
    val id: ByteArray,
    val item: ExportItem,
    val size: Long,
)

/** One file the export writes, and how: cleaned by [plan], or exactly as stored when it is `null`. */
internal class ExportEntry(
    val id: ByteArray,
    val item: ExportItem,
    /** The item's size as stored: the length its plan was made for, and its share of the progress. */
    val size: Long,
    val plan: ScrubPlan?,
)

/**
 * What an export will write, and what it leaves behind before writing anything: [skipped] by the user's
 * choice, and the items planning could not read — [unverified] where their check failed, [needsUpdate] where a
 * newer version of the app saved them, [unreadable] otherwise. Counts only.
 */
internal class ExportSelection(
    val entries: List<ExportEntry>,
    val skipped: Int,
    val unverified: Int,
    val unreadable: Int,
    val needsUpdate: Int,
)

/**
 * Decides how each of [candidates] leaves, from its plan in [plans]. With [removeDetails] on, a cleanable
 * item is cleaned; every other item that was read leaves as stored — except one that could not be cleaned,
 * which leaves only when [exportUncleanable] says so and is skipped otherwise (a supported file never goes
 * uncleaned unless the user chose it). With it off, every item read leaves as stored.
 */
internal fun selectForExport(
    candidates: List<ExportCandidate>,
    plans: ExportPlans,
    removeDetails: Boolean,
    exportUncleanable: Boolean,
): ExportSelection {
    val entries = mutableListOf<ExportEntry>()
    var skipped = 0
    var unverified = 0
    var unreadable = 0
    var needsUpdate = 0
    for (candidate in candidates) {
        val leave = { plan: ScrubPlan? -> entries += ExportEntry(candidate.id, candidate.item, candidate.size, plan) }
        when (val planned = plans.planFor(candidate.id)) {
            is ItemPlan.Clean -> {
                leave(if (removeDetails) planned.plan else null)
            }

            ItemPlan.AsStored -> {
                leave(null)
            }

            is ItemPlan.CouldNotClean -> {
                if (exportUncleanable || !removeDetails) leave(null) else skipped++
            }

            is ItemPlan.Unreadable -> {
                when {
                    planned.error.failsVerification() -> unverified++
                    planned.error == VaultError.Crypto.UnsupportedFormatVersion -> needsUpdate++
                    else -> unreadable++
                }
            }

            null -> {
                unreadable++
            }
        }
    }
    return ExportSelection(entries, skipped, unverified, unreadable, needsUpdate)
}

/**
 * Whether reading an item failed its check — a chunk or the whole file not what was stored, or a container
 * too damaged to check. Said as the viewer says it: the file may have changed, never a cause the check
 * cannot know.
 */
internal fun VaultError.failsVerification(): Boolean =
    this == VaultError.Crypto.IntegrityFailure || this == VaultError.Crypto.MalformedContainer
