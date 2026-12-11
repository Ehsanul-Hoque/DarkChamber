package dev.ehsanfahad.darkchamber.app.share

import android.app.PendingIntent
import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff

/** How a share's copies are offered on Android. */
internal enum class ShareAction {
    /** One copy, to the apps that take a file (`ACTION_SEND`). */
    Send,

    /** Several copies at once (`ACTION_SEND_MULTIPLE`). */
    SendMany,

    /** One copy, to the apps that open its type, read-only (`ACTION_VIEW`) — Open in…. */
    View,
}

/** The action for [copies] copies, or `null` when nothing can be offered: none, or Open in… for more than one. */
internal fun shareAction(
    copies: Int,
    openIn: Boolean,
): ShareAction? =
    when {
        copies < 1 -> null
        openIn -> ShareAction.View.takeIf { copies == 1 }
        copies == 1 -> ShareAction.Send
        else -> ShareAction.SendMany
    }

/** The type an intent carries for a copy stored as [mime]: lower case, without parameters; unreadable → bytes. */
internal fun intentMime(mime: String): String {
    val bare = mime.substringBefore(';').trim().lowercase()
    return if (READABLE_MIME.matches(bare)) bare else ANY_BYTES
}

/** A type and a subtype, each without spaces or another slash. */
private val READABLE_MIME = Regex("""[^/\s]+/[^/\s]+""")

private const val ANY_BYTES = "application/octet-stream"

/**
 * The one type for several copies: theirs when they share it, the kind with any subtype when they share a kind
 * (several kinds of image), else any type at all.
 */
internal fun sharedMime(mimes: List<String>): String {
    val types = mimes.map(::intentMime).distinct()
    val kinds = types.map { it.substringBefore('/') }.distinct()
    return when {
        types.size == 1 -> types.single()
        kinds.size == 1 -> "${kinds.single()}/*"
        else -> "*/*"
    }
}

/** What happened around the chooser, as the waiting for its answer sees it. */
internal enum class ChooserEvent {
    /** Our activity paused — the chooser came up over it. */
    Paused,

    /** Our activity resumed. */
    Resumed,

    /** Our activity stopped. */
    Stopped,

    /** Our activity was destroyed to be recreated for a configuration change. */
    Recreated,

    /** The chooser reported the app the user picked. */
    Chosen,

    /** Our activity was destroyed for good; nothing will come back to it. */
    Gone,
}

/**
 * Decides, from what it has seen, whether the chooser was answered: an app picked, or the chooser dismissed —
 * our activity resuming after the chooser paused it, with no pick reported (measured on all three phones: the pick is
 * reported before our activity stops or resumes). A resume seen before any pause is the activity's own state replayed
 * to a new observer, not an answer. A configuration change (a rotation, a dark-mode switch, a split-screen resize)
 * recreates the activity but ends nothing: the chooser is still up, and the wait goes on with the new activity. Once
 * answered, nothing else counts.
 */
internal class ChooserWatch {
    private var paused = false
    private var stopped = false
    private var answered = false

    /** The answer once [event] decides it, else `null` — wait on. */
    fun seen(event: ChooserEvent): Handoff? {
        if (answered) return null
        val answer =
            when (event) {
                ChooserEvent.Paused -> {
                    paused = true
                    null
                }

                ChooserEvent.Resumed -> {
                    Handoff.NotPicked.takeIf { paused }
                }

                ChooserEvent.Stopped -> {
                    stopped = true
                    null
                }

                ChooserEvent.Recreated -> {
                    // Recreated while the chooser still covers it (paused; the stop on the way to the relaunch is no
                    // event), the new activity is taken through a resume and back to paused: that resume is no answer,
                    // the pause after it re-arms. Recreated only on the way back (stopped for real behind a
                    // full-screen chooser, recreated as it shows again), the next resume is the way back.
                    paused = stopped
                    stopped = false
                    null
                }

                ChooserEvent.Chosen -> {
                    Handoff.Picked
                }

                ChooserEvent.Gone -> {
                    Handoff.NotPicked
                }
            }
        answered = answer != null
        return answer
    }
}

/**
 * What our activity's stop means to the wait: nothing when it is on the way to a recreation — Android stops an
 * activity before relaunching it even when the chooser only paused it — else a stop.
 */
internal fun stoppedEvent(changingConfigurations: Boolean): ChooserEvent? =
    if (changingConfigurations) null else ChooserEvent.Stopped

/** What our activity's destruction means to the wait: a recreation for a configuration change, or the end. */
internal fun destroyedEvent(changingConfigurations: Boolean): ChooserEvent =
    if (changingConfigurations) ChooserEvent.Recreated else ChooserEvent.Gone

/**
 * The flags for the chooser's pick callback: mutable on Android 12 and later, where the system can fill in the picked
 * app only on an intent declared mutable (before 12 every one is); the current one updated, as the spike's probe ran.
 */
internal fun chooserCallbackFlags(sdk: Int): Int =
    if (sdk >= MUTABLE_FROM) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
    } else {
        PendingIntent.FLAG_UPDATE_CURRENT
    }

/** Android 12, where a pending intent must say whether the system may fill it in. */
private const val MUTABLE_FROM = 31
