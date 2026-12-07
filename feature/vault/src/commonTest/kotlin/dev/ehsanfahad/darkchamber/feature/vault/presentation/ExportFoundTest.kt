package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDetail
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What the export dialog shows where the Found list goes. "Nothing to remove was found." is a claim about files
 * that were checked; over files nobody could check — couldn't be cleaned, left as stored, unreadable — it would say
 * more than the code knows, so the place stays empty and the lines below it say why.
 */
class ExportFoundTest {
    private val checked =
        ExportState.Asking(
            files = 0,
            onlyName = null,
            checking = false,
            checked = 0,
            found = emptySet(),
            notCleaned = 0,
            couldNotClean = 0,
            unverified = 0,
            unreadable = 0,
            removeDetails = true,
            exportUncleanable = false,
            toExport = 0,
        )

    @Test
    fun while_checking_it_says_how_far_the_check_has_got() {
        val asking = checked.copy(files = 3, checking = true, checked = 1, cleanable = 1)

        assertEquals(FoundShows.Checking, asking.foundShows())
        assertEquals(FoundShows.Checking, asking.copy(found = setOf(ExportDetail.Location)).foundShows())
    }

    @Test
    fun what_the_checked_files_held_is_listed() {
        val asking = checked.copy(files = 2, checked = 2, cleanable = 2, found = setOf(ExportDetail.Location))

        assertEquals(FoundShows.Details, asking.foundShows())
    }

    @Test
    fun a_checked_file_that_held_nothing_says_so() {
        assertEquals(FoundShows.NothingFound, checked.copy(files = 1, checked = 1, cleanable = 1).foundShows())
        assertEquals(
            FoundShows.NothingFound,
            checked.copy(files = 5, checked = 5, cleanable = 1, couldNotClean = 4).foundShows(),
            "the one file checked held nothing; the others are counted below",
        )
    }

    @Test
    fun files_that_could_not_be_cleaned_claim_nothing_about_what_they_hold() {
        val asking = checked.copy(files = 5, checked = 5, couldNotClean = 5)

        assertEquals(FoundShows.Nothing, asking.foundShows())
    }

    @Test
    fun files_left_as_stored_claim_nothing_about_what_they_hold() {
        val asking = checked.copy(files = 3, checked = 3, notCleaned = 3, toExport = 3)

        assertEquals(FoundShows.Nothing, asking.foundShows())
    }

    @Test
    fun files_that_could_not_be_read_claim_nothing_about_what_they_hold() {
        val asking = checked.copy(files = 6, checked = 5, unverified = 2, unreadable = 3, needsUpdate = 1)

        assertEquals(FoundShows.Nothing, asking.foundShows())
    }
}
