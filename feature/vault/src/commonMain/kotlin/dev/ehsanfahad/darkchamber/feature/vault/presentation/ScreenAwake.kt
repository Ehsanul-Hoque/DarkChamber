package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenDisplay

/** What can hold a screen awake. */
internal enum class AwakeHolder {
    /** A viewer page that plays. */
    Playback,

    /** An export that writes. */
    Export,
}

/**
 * Who holds one screen awake. The display is kept on while any holder holds it and let sleep only when the last
 * one lets go: one holder letting go must not let the screen sleep under another — a video ending halfway
 * through an export would let the phone sleep, and the lock that follows stops the export.
 *
 * One per screen. Two screens never hold at once: an export holds the screen it started from until its result
 * is dismissed, so no other screen can be opened over it.
 */
internal class ScreenAwake(
    private val display: ScreenDisplay,
) {
    private val holding = mutableSetOf<AwakeHolder>()

    /** [holder] holds the screen awake while [on]; `false` lets go of its hold. */
    fun hold(
        holder: AwakeHolder,
        on: Boolean,
    ) {
        val before = holding.isNotEmpty()
        if (on) holding += holder else holding -= holder
        val now = holding.isNotEmpty()
        if (now != before) display.keepScreenOn(now)
    }
}
