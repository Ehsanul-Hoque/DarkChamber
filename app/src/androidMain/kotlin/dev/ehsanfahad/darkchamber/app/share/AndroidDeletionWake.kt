package dev.ehsanfahad.darkchamber.app.share

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import dev.ehsanfahad.darkchamber.app.nowEpochMillis

/**
 * Android's [DeletionWake]: an inexact alarm, allowed while the phone idles, that starts the app's process if it is not
 * running and reads the shared copies again ([SharedCopiesReceiver]). Inexact on purpose — an exact one needs a
 * permission of its own — so it is set in steps ([wakeDelay]), each early enough that Android's lateness still lands it
 * by the deadline. Android can hold an app back for longer still (app standby, a maker's battery manager), which is why
 * the start-up check stays the backstop. One alarm at a time: setting it again replaces it.
 *
 * Measured choice: alarms, not jobs — a job waiting on the same conditions ran far later, or not at all, on the phones
 * this was measured on. Nothing here logs.
 */
internal class AndroidDeletionWake(
    private val context: Context,
    private val now: () -> Long = ::nowEpochMillis,
) : DeletionWake {
    override fun set(deadline: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val at = SystemClock.elapsedRealtime() + wakeDelay(now(), deadline)
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, wakeIntent())
    }

    override fun cancel() {
        context.getSystemService(AlarmManager::class.java)?.cancel(wakeIntent())
    }

    /** The one wake, to our own receiver by name: immutable, so nothing can change where it goes. */
    private fun wakeIntent(): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, SharedCopiesReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
