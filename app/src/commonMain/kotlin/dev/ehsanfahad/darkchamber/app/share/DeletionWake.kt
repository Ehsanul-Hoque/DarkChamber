package dev.ehsanfahad.darkchamber.app.share

/**
 * The platform's wake-up for deleting shared copies when the app is not running: at its time the app reads the area
 * again ([SharedCopiesKeeper.refresh]) — deleting what is past its deadline — and the keeper sets the next wake for
 * what is left. Android binds one; where the platform runs nothing in the background (iOS) none is bound, and the
 * start-up check alone deletes copies the app did not see expire.
 */
interface DeletionWake {
    /** Wake the app in time for [deadline] (epoch milliseconds); replaces any wake already set. */
    fun set(deadline: Long)

    /** No copies are kept: no wake is needed. */
    fun cancel()
}

/**
 * How long after [now] to wake for [deadline], both epoch milliseconds. The platform may run a wake late by up to
 * three quarters of its delay (measured on Android), so each wake is set at the time left divided by 1.75 — even at
 * its latest it comes by the deadline — and the keeper sets the next one then, for what is left. Under a minute left,
 * the wake is set at the deadline itself, late by at most three quarters of that minute. A deadline already past wakes
 * at once.
 */
internal fun wakeDelay(
    now: Long,
    deadline: Long,
): Long {
    val left = (deadline - now).coerceAtLeast(0)
    // Divided by 1.75 in whole milliseconds, rounded down: a delay times 1.75 never passes what is left.
    return if (left <= LAST_STEP_MILLIS) left else left * STEP_PARTS / LATEST_PARTS
}

/** The time left under which the wake is set at the deadline itself. */
private const val LAST_STEP_MILLIS = 60_000L

/**
 * A wake's delay, and the latest it may run, in sevenths of the time left: 4 sevenths, plus the platform's lateness
 * of three quarters of that (3 sevenths), is all 7 — the step is 1 / 1.75 of what is left.
 */
private const val STEP_PARTS = 4L
private const val LATEST_PARTS = 7L
