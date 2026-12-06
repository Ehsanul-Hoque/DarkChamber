package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.feature.vault.FakeScreenDisplay
import kotlin.test.Test
import kotlin.test.assertEquals

/** [ScreenAwake]: the screen sleeps only when nothing holds it. */
class ScreenAwakeTest {
    private val display = FakeScreenDisplay()
    private val awake = ScreenAwake(display)

    @Test
    fun one_holder_keeps_the_screen_on_and_lets_it_sleep() {
        awake.hold(AwakeHolder.Export, true)
        awake.hold(AwakeHolder.Export, false)

        assertEquals(listOf("awake:true", "awake:false"), display.calls)
    }

    @Test
    fun the_screen_sleeps_only_when_the_last_holder_lets_go() {
        awake.hold(AwakeHolder.Playback, true)
        awake.hold(AwakeHolder.Export, true)
        awake.hold(AwakeHolder.Playback, false)
        assertEquals(listOf("awake:true"), display.calls, "playback ended under an export")

        awake.hold(AwakeHolder.Playback, true)
        awake.hold(AwakeHolder.Export, false)
        assertEquals(listOf("awake:true"), display.calls, "an export ended under playback")

        awake.hold(AwakeHolder.Playback, false)
        assertEquals(listOf("awake:true", "awake:false"), display.calls)
    }

    @Test
    fun a_hold_said_twice_tells_the_display_once() {
        awake.hold(AwakeHolder.Export, true)
        awake.hold(AwakeHolder.Export, true)
        awake.hold(AwakeHolder.Export, false)
        awake.hold(AwakeHolder.Export, false)

        assertEquals(listOf("awake:true", "awake:false"), display.calls)
    }
}
