package dev.ehsanfahad.darkchamber.app.ui

import dev.ehsanfahad.darkchamber.app.share.SharedCopiesState
import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * What the countdown strip says, as the English a user reads: the time left in whole minutes, "about" since a deletion
 * can run late, and never a file, a type or a count of what was shared.
 */
class SharedCopiesFormatTest : ResourceTest() {
    private val deadline = 1_796_750_000_000L
    private val minute = 60_000L

    private suspend fun at(msLeft: Long): String =
        assertNotNull(SharedCopiesFormat.line(SharedCopiesState.Kept(deadline), deadline - msLeft)).resolve()

    @Test
    fun nothing_kept_says_nothing() {
        assertNull(SharedCopiesFormat.line(SharedCopiesState.None, deadline))
    }

    /** Whole minutes, counted up: a part of a minute left counts as one more. */
    @Test
    fun the_time_left_is_told_in_whole_minutes() =
        runTest {
            assertEquals("Shared copies are deleted in about 30 minutes.", at(30 * minute))
            assertEquals("Shared copies are deleted in about 5 minutes.", at(4 * minute + 1))
            assertEquals("Shared copies are deleted in about 2 minutes.", at(minute + 1))
            assertEquals("Shared copies are deleted in about 1 minute.", at(minute))
        }

    @Test
    fun under_a_minute_says_so() =
        runTest {
            assertEquals("Shared copies are deleted in under a minute.", at(minute - 1))
            assertEquals("Shared copies are deleted in under a minute.", at(1))
        }

    /** The deadline reached and the copies not yet gone: the deletion is under way. */
    @Test
    fun at_or_past_the_deadline_they_are_being_deleted() =
        runTest {
            assertEquals("Shared copies are being deleted.", at(0))
            assertEquals("Shared copies are being deleted.", at(-5 * minute))
        }

    /** A Delete now that failed: said, with when they are tried again — and nothing claimed gone. */
    @Test
    fun a_failed_delete_says_so() =
        runTest {
            assertEquals(
                "Some shared copies couldn't be deleted. DarkChamber tries again when it next opens.",
                assertNotNull(SharedCopiesFormat.line(SharedCopiesState.CouldNotDelete, deadline)).resolve(),
            )
        }

    @Test
    fun the_button_reads_delete_now() =
        runTest {
            assertEquals("Delete now", SharedCopiesFormat.deleteNow().resolve())
        }

    /** No line promises a wipe, an exact time, or names what was shared. */
    @Test
    fun no_line_claims_more_than_the_code_does() =
        runTest {
            val lines =
                listOf(30 * minute, 4 * minute + 1, minute, minute - 1, 0L).map { at(it) } +
                    assertNotNull(SharedCopiesFormat.line(SharedCopiesState.CouldNotDelete, deadline)).resolve()
            for (line in lines.map { it.lowercase() }) {
                for (claim in listOf("wipe", "erase", "securely", "exactly", "permanent", "photo", "file ", "files")) {
                    assertFalse(claim in line, "'$claim' in: $line")
                }
            }
        }
}
