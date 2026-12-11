package dev.ehsanfahad.darkchamber.feature.vault.api

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * How long a share's copies are kept after the hand-off: the choices the dialog offers and the one it starts on. Set
 * from measuring real receiving apps, which each copied what they were handed within seconds of the user's own tap —
 * the time covers the person on the other app's screen, not the app.
 */
object ShareKeep {
    val choices: List<Duration> = listOf(2.minutes, 5.minutes, 15.minutes, 30.minutes)
    val default: Duration = 5.minutes

    /** The longest a share may keep its copies — a deadline further ahead than this was not set by a share. */
    val longest: Duration = choices.max()
}

/**
 * The platform seam for handing vault items to another app — Share, and Open in… — through short-lived plaintext
 * copies. The implementations live in the app module, which owns the copies' storage and the platform's share sheet
 * and app chooser; this module states the contract and writes the copies through its export's verified write.
 *
 * Copies exist only for a share: written into a [PendingShare], handed over once, and deleted at once when nothing
 * takes them. Kept after a hand-off only until the deadline the user chose — the app module's to enforce.
 */
interface ShareHandoff {
    /**
     * Whether the user chooses how long the copies are kept. Where the platform deletes them as soon as its share sheet
     * closes (iOS), a choice would be a control that does nothing, so none is offered.
     */
    val offersKeepChoice: Boolean

    /**
     * Whether an earlier share's copies are kept now. A share picked while they are takes the later of the two
     * deadlines for all of them, and the dialog says so.
     */
    val earlierCopiesKept: Boolean

    /**
     * Whether copies of [sizes] fit where they are written, with room to spare — asked before any copy is written.
     * `false` when the free space cannot be read.
     */
    fun hasRoomFor(sizes: List<Long>): Boolean

    /** A new, empty share for the export's write to fill. */
    fun newShare(): PendingShare
}

/**
 * One share's copies, from the first written until an app is picked or the share is given up. The export's write
 * fills it as it fills any destination; closing it at the write's end keeps the copies for the hand-off.
 */
interface PendingShare : ExportDestination {
    /**
     * Show the platform's share sheet for every copy, and say whether an app was picked. Picked, the copies are kept
     * for [keepFor] (one of [ShareKeep.choices]) — or as long as the platform keeps them, where it offers no choice.
     */
    suspend fun share(keepFor: Duration): Handoff

    /** Offer the one copy to the apps that can open it, read-only, and say whether one was picked; kept as [share]. */
    suspend fun openIn(keepFor: Duration): Handoff

    /**
     * Delete this share's copies now: nothing was picked, or the share ended before its hand-off. Does nothing once
     * the copies were handed over — the receiving app may still be reading them — and nothing more when called again.
     * Never throws.
     */
    fun discard()
}

/** What offering a share's copies to other apps gave. */
enum class Handoff {
    /** The user picked an app; the copies are its to read until their deadline. */
    Picked,

    /** No app was picked — the sheet was dismissed, or nothing could take the copies. Nothing was handed over. */
    NotPicked,
}
