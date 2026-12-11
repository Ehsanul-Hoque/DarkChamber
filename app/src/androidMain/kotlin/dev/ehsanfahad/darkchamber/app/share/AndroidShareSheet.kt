package dev.ehsanfahad.darkchamber.app.share

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import dev.ehsanfahad.darkchamber.app.export.ShareCopy
import dev.ehsanfahad.darkchamber.app.picker.awaitActivityResult
import dev.ehsanfahad.darkchamber.app.system.SystemUiHandoff
import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.random.Random

/**
 * Android's app chooser as the [ShareSheet]: a share's copies go out through the app's `FileProvider`, which serves
 * only the shared copies' folder, with a read grant for the app picked and never a write one.
 *
 * The chooser reports the pick to a callback of ours before the picked app comes forward; our activity resuming with
 * no pick reported is the chooser dismissed (both measured on the three phones). The wait runs as a [SystemUiHandoff]:
 * an app's own full-screen chooser stops our activity, which must not lock the vault before the pick — the pick locks
 * it instead. A callback arriving once the wait is over finds nobody listening. Before the chooser, on Android 13 and
 * later, the notification permission is asked while not granted ([asksForNotifications]).
 *
 * Which action, which types and when the chooser has answered are decided in tested functions ([shareAction],
 * [intentMime], [sharedMime], [ChooserWatch]); this class is the glue a device run checks. Nothing here logs.
 */
internal class AndroidShareSheet(
    private val context: Context,
    private val activity: () -> FragmentActivity?,
    private val handoff: SystemUiHandoff,
) : ShareSheet {
    override val offersKeepChoice: Boolean get() = true

    override suspend fun offer(
        copies: List<ShareCopy>,
        openIn: Boolean,
        onPicked: () -> Boolean,
    ): Handoff {
        val action = shareAction(copies.size, openIn)
        val host = activity()
        val uris = if (action != null && host != null) urisOf(copies) else null
        if (action == null || host == null || uris == null) return Handoff.NotPicked
        val target = offering(action, uris, copies.map { it.mime })
        return handoff.during {
            askForNotifications(host)
            awaitChooser(host, target, onPicked)
        }
    }

    /**
     * Asks for the notification permission first, where it is needed and not granted: the notification is how the
     * copies' deletion shows once the app is left. Refused or not, the share goes on — without a notification.
     */
    private suspend fun askForNotifications(host: FragmentActivity) {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!asksForNotifications(Build.VERSION.SDK_INT, granted)) return
        host.awaitActivityResult(
            keyPrefix = "darkchamber-notifications",
            contract = ActivityResultContracts.RequestPermission(),
            input = Manifest.permission.POST_NOTIFICATIONS,
        )
    }

    /** Each copy's address through the app's provider, or `null` if one lies outside what it serves. */
    private fun urisOf(copies: List<ShareCopy>): List<Uri>? =
        try {
            val authority = context.packageName + AUTHORITY_SUFFIX
            copies.map { FileProvider.getUriForFile(context, authority, File(it.copy.path.toString())) }
        } catch (_: IllegalArgumentException) {
            null
        }

    /** Starts the chooser over [host] and waits for its answer; reports a pick through [onPicked] as it arrives. */
    private suspend fun awaitChooser(
        host: FragmentActivity,
        target: Intent,
        onPicked: () -> Boolean,
    ): Handoff {
        // One callback address per offer, so a pick reported for an earlier chooser is never taken for this one's.
        val pickedAction = context.packageName + PICKED_ACTION + Random.nextLong()
        var receiver: BroadcastReceiver? = null
        var activities: ChooserActivities? = null
        val app = context.applicationContext as Application
        try {
            return suspendCancellableCoroutine { waiting ->
                val watch = ChooserWatch()
                val seen: (ChooserEvent) -> Unit = { event ->
                    watch.seen(event)?.let { answer ->
                        // The pick is handed over here, on the main thread, before the picked app can read anything.
                        if (answer == Handoff.Picked) onPicked()
                        if (waiting.isActive) waiting.resume(answer)
                    }
                }
                receiver =
                    object : BroadcastReceiver() {
                        override fun onReceive(
                            context: Context,
                            intent: Intent,
                        ) {
                            seen(ChooserEvent.Chosen)
                        }
                    }.also {
                        ContextCompat.registerReceiver(
                            context,
                            it,
                            IntentFilter(pickedAction),
                            ContextCompat.RECEIVER_NOT_EXPORTED,
                        )
                    }
                // The app's activities, not this one alone: a configuration change replaces it with a new one under
                // the chooser, and the wait goes on with that one.
                activities = ChooserActivities(host.javaClass, seen).also(app::registerActivityLifecycleCallbacks)
                if (!startChooser(host, target, pickedAction)) seen(ChooserEvent.Gone)
            }
        } finally {
            receiver?.let { context.unregisterReceiver(it) }
            activities?.let(app::unregisterActivityLifecycleCallbacks)
        }
    }

    /** Starts the chooser for [target], its pick reported to [pickedAction]; `false` when it could not start. */
    private fun startChooser(
        host: FragmentActivity,
        target: Intent,
        pickedAction: String,
    ): Boolean {
        val callback =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(pickedAction).setPackage(context.packageName),
                chooserCallbackFlags(Build.VERSION.SDK_INT),
            )
        return try {
            host.startActivity(Intent.createChooser(target, null, callback.intentSender))
            true
        } catch (_: RuntimeException) {
            // No chooser could start, or the system refused the hand-over itself (too many copies to pass).
            false
        }
    }

    private companion object {
        /** The provider's authority after the package name — as `androidApp`'s manifest declares it. */
        const val AUTHORITY_SUFFIX = ".shared"
        const val PICKED_ACTION = ".SHARE_PICKED."
    }
}

/**
 * What our activities do while the chooser is up, told to [seen] as chooser events — those of [activityClass] only,
 * the one the chooser was started from and any it is recreated as.
 */
private class ChooserActivities(
    private val activityClass: Class<out Activity>,
    private val seen: (ChooserEvent) -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private fun tell(
        activity: Activity,
        event: ChooserEvent,
    ) {
        if (activity.javaClass == activityClass) seen(event)
    }

    override fun onActivityPaused(activity: Activity) = tell(activity, ChooserEvent.Paused)

    override fun onActivityResumed(activity: Activity) = tell(activity, ChooserEvent.Resumed)

    override fun onActivityStopped(activity: Activity) {
        stoppedEvent(activity.isChangingConfigurations)?.let { tell(activity, it) }
    }

    override fun onActivityDestroyed(activity: Activity) =
        tell(activity, destroyedEvent(activity.isChangingConfigurations))

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit
}

/**
 * The intent offering [uris] by [action], each read-only to the app picked. Private: it checks nothing itself, so only
 * the sheet — which decided the action and the types — may build one.
 */
private fun offering(
    action: ShareAction,
    uris: List<Uri>,
    mimes: List<String>,
): Intent {
    val intent =
        when (action) {
            ShareAction.Send -> {
                Intent(Intent.ACTION_SEND)
                    .setType(intentMime(mimes.single()))
                    .putExtra(Intent.EXTRA_STREAM, uris.single())
            }

            ShareAction.SendMany -> {
                Intent(Intent.ACTION_SEND_MULTIPLE)
                    .setType(sharedMime(mimes))
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }

            ShareAction.View -> {
                Intent(Intent.ACTION_VIEW).setDataAndType(uris.single(), intentMime(mimes.single()))
            }
        }
    // The grant travels with the clip, through the chooser to the app picked: read only, for these copies only.
    intent.clipData =
        ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
