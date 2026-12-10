package dev.ehsanfahad.darkchamber.app.share

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.ehsanfahad.darkchamber.app.R
import dev.ehsanfahad.darkchamber.app.ui.SharedCopiesFormat
import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.coroutines.CoroutineContext

/**
 * Android's [SharedCopiesNotice]: a silent notification on a low-importance channel while copies are kept — "Deleted
 * at about <time>" in the phone's own time format, Delete now as its button, a tap opening the app. Shown on the lock
 * screen as it is: it names nothing. It stays until the copies are gone — the keeper takes it away then — so it never
 * disappears while copies remain. Without the permission, nothing is shown and nothing else changes.
 *
 * The words are resources, read off the composition, so a notice is posted a moment after the state it shows; a newer
 * state cancels a post not yet made, and taking it away is immediate. Nothing here logs.
 */
internal class AndroidSharedCopiesNotice(
    private val context: Context,
    mainContext: CoroutineContext,
) : SharedCopiesNotice {
    private val scope = CoroutineScope(mainContext + SupervisorJob())
    private var posting: Job? = null

    override fun show(state: SharedCopiesState) {
        posting?.cancel()
        val manager = NotificationManagerCompat.from(context)
        if (state == SharedCopiesState.None) {
            manager.cancel(NOTICE_ID)
            return
        }
        val time =
            (state as? SharedCopiesState.Kept)?.let {
                DateFormat.getTimeFormat(context).format(Date(SharedCopiesFormat.noticeDeadline(it.deadline)))
            }
        val line = SharedCopiesFormat.noticeText(state, time.orEmpty()) ?: return
        posting = scope.launch { post(manager, line.resolve()) }
    }

    private suspend fun post(
        manager: NotificationManagerCompat,
        text: String,
    ) {
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannelCompat
                .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(SharedCopiesFormat.noticeChannel().resolve())
                .setDescription(SharedCopiesFormat.noticeChannelDescription().resolve())
                .build(),
        )
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_shared_copies)
                .setContentTitle(SharedCopiesFormat.noticeTitle().resolve())
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(openApp())
                .addAction(0, SharedCopiesFormat.deleteNow().resolve(), deleteNowIntent())
                .build()
        try {
            manager.notify(NOTICE_ID, notification)
        } catch (_: SecurityException) {
            // The permission was taken back between the check and the post: no notification, nothing else changes.
        }
    }

    /** Opens the app as its launcher icon does — at the lock screen when the vault is locked. */
    private fun openApp(): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }

    /** Delete now, to the app's own receiver by name: immutable, so nothing can change where it goes. */
    private fun deleteNowIntent(): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            DELETE_NOW_REQUEST,
            Intent(context, SharedCopiesWakeReceiver::class.java).setAction(DELETE_NOW_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private companion object {
        const val CHANNEL_ID = "shared_copies"
        const val NOTICE_ID = 1
        const val DELETE_NOW_REQUEST = 1
    }
}

/**
 * Whether to ask for the notification permission before offering a share: on Android 13 and later, where notifications
 * need it, while it is not granted. Asked each share until granted — Android itself stops prompting after a second
 * refusal, so this asks at most twice ever.
 */
internal fun asksForNotifications(
    sdk: Int,
    granted: Boolean,
): Boolean = sdk >= Build.VERSION_CODES.TIRAMISU && !granted

/** Whether an intent reaching the shared copies' receiver is the notification's Delete now, rather than the wake. */
internal fun deletesNow(action: String?): Boolean = action == DELETE_NOW_ACTION

/** The action of the notification's Delete now; the wake carries none. */
internal const val DELETE_NOW_ACTION = "dev.ehsanfahad.darkchamber.action.DELETE_SHARED_COPIES"
