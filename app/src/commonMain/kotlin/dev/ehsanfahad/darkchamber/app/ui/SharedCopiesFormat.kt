package dev.ehsanfahad.darkchamber.app.ui

import dev.ehsanfahad.darkchamber.app.resources.Res
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_being_deleted
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_delete_now
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_left
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_not_all_deleted
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_under_a_minute
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesState
import dev.ehsanfahad.darkchamber.core.designsystem.Copy

/**
 * The countdown strip's words. The time left is told in whole minutes, counted up, and with "about": the deletion is
 * exact while the app runs but can run late when it does not, and a ticking clock would promise more. Nothing names a
 * file, a type or a count of what was shared.
 */
internal object SharedCopiesFormat {
    /** The strip's line for [state] at [nowMillis], or `null` when nothing is kept and there is no strip. */
    fun line(
        state: SharedCopiesState,
        nowMillis: Long,
    ): Copy? =
        when (state) {
            SharedCopiesState.None -> null
            SharedCopiesState.CouldNotDelete -> Copy.Text(Res.string.shared_copies_not_all_deleted)
            is SharedCopiesState.Kept -> timeLeft(state.deadline - nowMillis)
        }

    fun deleteNow(): Copy = Copy.Text(Res.string.shared_copies_delete_now)

    private fun timeLeft(msLeft: Long): Copy =
        when {
            msLeft <= 0 -> {
                Copy.Text(Res.string.shared_copies_being_deleted)
            }

            msLeft < MINUTE -> {
                Copy.Text(Res.string.shared_copies_under_a_minute)
            }

            else -> {
                val minutes = (msLeft + MINUTE - 1) / MINUTE
                Copy.Plural(Res.plurals.shared_copies_left, minutes.toInt(), listOf(Copy.Number(minutes)))
            }
        }

    private const val MINUTE = 60_000L
}
