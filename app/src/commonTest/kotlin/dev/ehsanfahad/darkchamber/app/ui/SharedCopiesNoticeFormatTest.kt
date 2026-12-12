package dev.ehsanfahad.darkchamber.app.ui

import dev.ehsanfahad.darkchamber.app.share.SharedCopiesState
import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What Android's notification says while shared copies are kept, as the English a user reads — on the lock screen as
 * it is, so never a file, a type or a count; a time of day with "about", since the deletion can run late.
 */
class SharedCopiesNoticeFormatTest : ResourceTest() {
    private val deadline = 1_796_750_040_000L

    @Test
    fun the_channel_and_the_title() =
        runTest {
            assertEquals("Shared copies", SharedCopiesFormat.noticeChannel().resolve())
            assertEquals(
                "While copies you shared are kept: when they're deleted, and a way to delete them now.",
                SharedCopiesFormat.noticeChannelDescription().resolve(),
            )
            assertEquals("Shared copies", SharedCopiesFormat.noticeTitle().resolve())
        }

    /** The time is the phone's own, handed in as written; the line says what Android can do to it. */
    @Test
    fun kept_copies_say_when_they_are_deleted() =
        runTest {
            val line = SharedCopiesFormat.noticeText(SharedCopiesState.Kept(deadline), "2:35 PM")

            assertEquals(
                "Deleted at about 2:35 PM — later if Android holds DarkChamber back, and at the latest the next time " +
                    "you open DarkChamber.",
                assertNotNull(line).resolve(),
            )
        }

    /** A Delete now that failed shows the strip's own line: nothing claimed gone. */
    @Test
    fun a_failed_delete_says_so() =
        runTest {
            assertEquals(
                "Some shared copies couldn't be deleted. DarkChamber tries again when it next opens.",
                assertNotNull(SharedCopiesFormat.noticeText(SharedCopiesState.CouldNotDelete, "14:35")).resolve(),
            )
        }

    @Test
    fun nothing_kept_has_no_notification() {
        assertNull(SharedCopiesFormat.noticeText(SharedCopiesState.None, "14:35"))
    }

    /** Nothing in the notification's words promises more than the code does, or names what was shared. */
    @Test
    fun no_line_overclaims() =
        runTest {
            val lines =
                listOf(
                    SharedCopiesFormat.noticeChannel(),
                    SharedCopiesFormat.noticeChannelDescription(),
                    SharedCopiesFormat.noticeTitle(),
                    assertNotNull(SharedCopiesFormat.noticeText(SharedCopiesState.Kept(deadline), "14:35")),
                ).map { it.resolve().lowercase() }
            for (word in listOf("wipe", "erase", "secure", "exactly", "permanent", "file", "photo", "video")) {
                lines.forEach { assertTrue(word !in it, "\"$word\" in \"$it\"") }
            }
        }

    /** The time told is rounded up to the minute: never a minute before the deletion can come. */
    @Test
    fun the_time_told_is_rounded_up_to_the_minute() {
        val minute = 60_000L
        val onTheMinute = 1_796_750_040_000L

        assertEquals(onTheMinute, SharedCopiesFormat.noticeDeadline(onTheMinute))
        assertEquals(onTheMinute + minute, SharedCopiesFormat.noticeDeadline(onTheMinute + 1))
        assertEquals(onTheMinute + minute, SharedCopiesFormat.noticeDeadline(onTheMinute + minute - 1))
    }
}
