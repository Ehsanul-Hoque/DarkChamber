package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import dev.ehsanfahad.darkchamber.feature.vault.api.PlayerKind
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenOrientation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What the video and audio player says: its clock, its speed, its controls and what a gesture shows,
 * as the English a user reads, resolved from the module's resources.
 */
class ViewerPlayerFormatTest : ResourceTest() {
    @Test
    fun a_play_time_reads_like_a_clock() =
        runTest {
            suspend fun time(ms: Long) = ViewerFormat.playTime(ms).resolve()
            assertEquals("0:00", time(0L))
            assertEquals("0:00", time(999L), "a second not yet reached is not shown")
            assertEquals("0:42", time(42_000L))
            assertEquals("1:51", time(111_500L))
            assertEquals("12:05", time(725_000L))
            assertEquals("59:59", time(3_599_000L))
            assertEquals("1:00:00", time(3_600_000L), "hours appear only when there are some")
            assertEquals("1:02:03", time(3_723_000L))
            assertEquals("12:34:56", time(45_296_000L))
            assertEquals("0:00", time(-3_000L), "never a minus sign")
        }

    @Test
    fun the_times_under_the_seek_bar_show_the_total_once_it_is_known() =
        runTest {
            assertEquals("0:42 / 1:51", ViewerFormat.playTimes(42_000L, 111_000L).resolve())
            assertEquals("0:42", ViewerFormat.playTimes(42_000L, null).resolve())
        }

    @Test
    fun the_seek_bar_is_spoken_as_where_it_stands() =
        runTest {
            assertEquals("Position", ViewerFormat.seekLabel().resolve())
            assertEquals("0:42 of 1:51", ViewerFormat.seekState(42_000L, 111_000L).resolve())
            assertEquals("0:42", ViewerFormat.seekState(42_000L, null).resolve())
        }

    @Test
    fun a_speed_is_written_without_trailing_zeros() =
        runTest {
            assertEquals("0.5×", ViewerFormat.speed(0.5f).resolve())
            assertEquals("0.75×", ViewerFormat.speed(0.75f).resolve())
            assertEquals("1×", ViewerFormat.speed(1f).resolve())
            assertEquals("1.05×", ViewerFormat.speed(1.05f).resolve())
            assertEquals("1.25×", ViewerFormat.speed(1.25f).resolve())
            assertEquals("1.5×", ViewerFormat.speed(1.5f).resolve())
            assertEquals("2×", ViewerFormat.speed(2f).resolve())
            assertEquals("Speed, 1.25×", ViewerFormat.speedDescription(1.25f).resolve())
        }

    @Test
    fun the_centre_control_says_what_pressing_it_does() =
        runTest {
            assertEquals("Play", ViewerFormat.centreControl(CentreControl.Play).resolve())
            assertEquals("Pause", ViewerFormat.centreControl(CentreControl.Pause).resolve())
            assertEquals("Play again", ViewerFormat.centreControl(CentreControl.Replay).resolve())
        }

    @Test
    fun the_orientation_button_names_where_it_turns_the_screen() =
        runTest {
            assertEquals("Landscape", ViewerFormat.orientationLabel(ScreenOrientation.Landscape).resolve())
            assertEquals("Portrait", ViewerFormat.orientationLabel(ScreenOrientation.Portrait).resolve())
            assertEquals(
                "Turn to landscape",
                ViewerFormat.orientationDescription(ScreenOrientation.Landscape).resolve(),
            )
            assertEquals("Turn to portrait", ViewerFormat.orientationDescription(ScreenOrientation.Portrait).resolve())
        }

    @Test
    fun a_screen_reader_can_show_and_hide_the_controls_from_the_picture() =
        runTest {
            assertEquals("Video", ViewerFormat.playerArea(PlayerKind.Video).resolve())
            assertEquals("Audio", ViewerFormat.playerArea(PlayerKind.Audio).resolve())
            assertEquals("Show controls", ViewerFormat.controlsAction(shown = false).resolve())
            assertEquals("Hide controls", ViewerFormat.controlsAction(shown = true).resolve())
            assertEquals("Back 10 seconds", ViewerFormat.skipAction(forward = false).resolve())
            assertEquals("Forward 10 seconds", ViewerFormat.skipAction(forward = true).resolve())
        }

    @Test
    fun a_gesture_shows_what_it_did() =
        runTest {
            assertEquals("+10 s", ViewerFormat.skipFeedback(forward = true).resolve())
            assertEquals(
                "${Char(0x2212)}10 s",
                ViewerFormat.skipFeedback(forward = false).resolve(),
                "a true minus sign",
            )
            assertEquals("60%", ViewerFormat.levelFeedback(0.6f).resolve())
            assertEquals("0%", ViewerFormat.levelFeedback(0f).resolve())
            assertEquals("100%", ViewerFormat.levelFeedback(1f).resolve())
            assertEquals("33%", ViewerFormat.levelFeedback(0.334f).resolve(), "rounded")
        }
}
