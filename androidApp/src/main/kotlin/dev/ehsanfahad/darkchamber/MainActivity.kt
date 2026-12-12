package dev.ehsanfahad.darkchamber

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.View
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.retainedComponent
import dev.ehsanfahad.darkchamber.app.VaultBootstrap
import dev.ehsanfahad.darkchamber.app.auth.ActivityHolder
import dev.ehsanfahad.darkchamber.app.root.DefaultLockedComponent
import dev.ehsanfahad.darkchamber.app.root.DefaultRootComponent
import dev.ehsanfahad.darkchamber.app.root.DefaultUnlockedComponent
import dev.ehsanfahad.darkchamber.app.root.RootComponent
import dev.ehsanfahad.darkchamber.app.system.SecretClipboard
import dev.ehsanfahad.darkchamber.app.ui.RootContent
import dev.ehsanfahad.darkchamber.core.crypto.BiometricAuthenticator
import kotlinx.coroutines.Dispatchers
import org.koin.core.context.GlobalContext

/**
 * The Android host of the Decompose session gate. A **`FragmentActivity`** because
 * `BiometricPrompt` requires one; it publishes itself to the [ActivityHolder] while resumed so the
 * biometric authenticator can present over it, and builds the [RootComponent] as a
 * `retainedComponent` so the gate (and any unlocked session) survives configuration changes without
 * being persisted (hard rule #5 — the session never touches saved state).
 */
class MainActivity : FragmentActivity() {
    private val koin get() = GlobalContext.get()
    private lateinit var root: RootComponent

    override fun onCreate(savedInstanceState: Bundle?) {
        // Both bars told explicitly that they sit on a dark background, so their icons are drawn
        // light. The default `enableEdgeToEdge()` uses SystemBarStyle.auto, which picks that from
        // the *device's* dark-mode setting rather than from what this app actually draws — and this
        // app is dark whatever the device is set to. On a phone in light mode auto chose dark icons
        // for a light background it assumed was there, leaving them invisible against ours.
        //
        // Pinned to dark rather than derived from the theme because there is only one theme to
        // derive from today. When the light theme becomes reachable this has to follow it instead,
        // or the same mismatch returns the other way up.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        // Unconditionally, for the whole app: screenshots and screen recording are blocked and the
        // app-switcher thumbnail is blank. Whole-app rather than per-screen on purpose — every
        // screen in the unlocked tree shows vault content, the locked tree shows the recovery key,
        // and a defence a new screen can forget to opt into is not a defence.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)

        root = retainedComponent { componentContext -> buildRoot(componentContext) }
        setContent { RootContent(root) }
        excludeWindowFromPlatformStructures()
        ContextCompat.registerReceiver(
            this,
            screenOff,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /**
     * The screen turning off locks the vault, even while a picker we launched is up. A full-screen picker has already
     * stopped this activity (a stop the gate deferred, the screen still on), so no second stop comes when the phone
     * goes to sleep — this is how the gate hears it. Only the system sends this broadcast.
     */
    private val screenOff =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                if (::root.isInitialized) root.lockIfUnlocked(screenOn = false)
            }
        }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        super.onDestroy()
    }

    /**
     * Keep this activity's window out of the platform's **autofill and content-capture structures**
     * — the companion to the secure flag above, for a channel that flag does not cover.
     *
     * A device settled that it does not cover it: with `FLAG_SECURE` set, focusing a text field
     * still started an autofill session for this activity and sent a fill request to the system's
     * autofill service in another process. The flag governs screenshots and non-secure displays.
     *
     * Why that matters, what travels, and why every dialog repeats this for its own window are all
     * in `ExcludeFromPlatformStructures`, which is the same exclusion written as a composable.
     * Here because this window exists before any composition does, and because a reader looking for
     * what hardens the app's window should find both halves in one place.
     *
     * The cost, stated plainly: a password manager cannot fill the passphrase field. That is the
     * right trade for a vault whose passphrase is the only way to its contents, and it is recorded
     * in `docs/THREAT_MODEL.md` beside the rest of the platform-exposure notes.
     *
     * Both properties are newer than this app's minimum, and on the versions that lack them the
     * framework they belong to does not exist either: autofill arrives in API 26 and the
     * content-capture flag in API 30.
     */
    private fun excludeWindowFromPlatformStructures() {
        val root = window.decorView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            root.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }
    }

    override fun onStart() {
        super.onStart()
        // Back on screen. Cancels a lock the gate deferred for a picker we launched — the user came
        // back, so the handoff was not abandoned.
        root.onForeground()
    }

    override fun onStop() {
        // Lock on a real background — but NOT on a configuration change (rotation), where the
        // retained root deliberately keeps the session across the Activity's recreation. The gate
        // itself defers (never skips) the lock while a picker we launched is still in flight; SAF
        // is a separate activity, so this callback is exactly what firing it looks like. A stop
        // because the screen went off is no picker: it locks at once (and so does [screenOff]).
        if (!isChangingConfigurations) {
            root.lockIfUnlocked(screenOn = getSystemService(PowerManager::class.java)?.isInteractive == true)
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        koin.get<ActivityHolder>().activity = this
    }

    override fun onPause() {
        // Only clear if it's still us — a newer Activity may already own the prompt host.
        val holder = koin.get<ActivityHolder>()
        if (holder.activity === this) holder.activity = null
        super.onPause()
    }

    private fun buildRoot(componentContext: ComponentContext): RootComponent =
        DefaultRootComponent(
            componentContext = componentContext,
            lockedFactory = { ctx, onUnlocked ->
                DefaultLockedComponent(
                    componentContext = ctx,
                    bootstrap = koin.get<VaultBootstrap>(),
                    authenticator = koin.get<BiometricAuthenticator>(),
                    clipboard = koin.get<SecretClipboard>(),
                    mainContext = Dispatchers.Main,
                    onUnlocked = onUnlocked,
                )
            },
            unlockedFactory = { ctx, vault, notSaved, onLock ->
                DefaultUnlockedComponent(
                    ctx,
                    vault,
                    koin,
                    notSavedRecord = notSaved,
                    onLock = onLock,
                    // Leaving on the second back press at the vault's grid. `finish()` rather than
                    // re-dispatching the press, which is not possible — a press a callback answered
                    // is consumed. Finishing runs `onStop` below with `isChangingConfigurations`
                    // false, so the session is torn down on the way out exactly as backgrounding
                    // tears it down; the notice says so.
                    onLeave = ::finish,
                )
            },
            // The same instance the file picker marks its round-trip on.
            handoff = koin.get(),
            // One for the process: the shared copies outlive this Activity as they outlive a lock.
            sharedCopies = koin.get(),
        )
}
