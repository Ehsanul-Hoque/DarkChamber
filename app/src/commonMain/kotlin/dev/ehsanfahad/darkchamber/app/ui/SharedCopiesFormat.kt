package dev.ehsanfahad.darkchamber.app.ui

import dev.ehsanfahad.darkchamber.app.resources.Res
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_being_deleted
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_channel
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_channel_description
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_delete_now
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_left
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_not_all_deleted
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_notice_kept
import dev.ehsanfahad.darkchamber.app.resources.shared_copies_notice_title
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

    /** The notification channel's name, as the phone's settings show it. */
    fun noticeChannel(): Copy = Copy.Text(Res.string.shared_copies_channel)

    fun noticeChannelDescription(): Copy = Copy.Text(Res.string.shared_copies_channel_description)

    fun noticeTitle(): Copy = Copy.Text(Res.string.shared_copies_notice_title)

    /**
     * The notification's line for [state], [time] being the deadline as a time of day in the phone's own format
     * ([noticeDeadline]) — or `null` when nothing is kept and there is no notification.
     */
    fun noticeText(
        state: SharedCopiesState,
        time: String,
    ): Copy? =
        when (state) {
            SharedCopiesState.None -> null
            SharedCopiesState.CouldNotDelete -> Copy.Text(Res.string.shared_copies_not_all_deleted)
            is SharedCopiesState.Kept -> Copy.Text(Res.string.shared_copies_notice_kept, listOf(Copy.Verbatim(time)))
        }

    /**
     * The deadline the notification tells, rounded up to the whole minute: a time of day has no seconds, and "about
     * 14:35" must not come before the deletion can.
     */
    fun noticeDeadline(deadline: Long): Long = (deadline + MINUTE - 1) / MINUTE * MINUTE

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
