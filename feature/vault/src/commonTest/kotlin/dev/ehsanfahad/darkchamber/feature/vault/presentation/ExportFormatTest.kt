package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDetail
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * What the export says, as the English a user reads, resolved from the module's resources — and, for every line
 * and every branch, what it must never claim: the scrub removes some details, not all; a file that leaves the
 * vault is no longer protected by it; a failed check cannot tell tampering from decay.
 */
class ExportFormatTest : ResourceTest() {
    private val open = Char(0x201C)
    private val close = Char(0x201D)

    private suspend fun read(copy: Copy?): String = assertNotNull(copy, "a line").resolve()

    @Test
    fun the_dialog_names_the_one_file_untouched_or_counts_the_files() =
        runTest {
            assertEquals("Export ${open}photo.jpg$close", read(ExportFormat.title(1, "photo.jpg")))
            // A name is what the user stored: never read as a format, never changed.
            assertEquals("Export ${open}100% %1\$s.txt$close", read(ExportFormat.title(1, "100% %1\$s.txt")))
            assertEquals("Export 12 files", read(ExportFormat.title(12, null)))
        }

    @Test
    fun the_dialog_lines_read_as_written() =
        runTest {
            assertEquals("Remove location and camera details", read(ExportFormat.removeDetails()))
            assertEquals("Found:", read(ExportFormat.found()))
            assertEquals("Nothing to remove was found.", read(ExportFormat.nothingFound()))
            assertEquals(
                "Every detail goes with the export, location and camera included.",
                read(ExportFormat.detailsKept()),
            )
            assertEquals(
                "Exported files leave the vault. They aren't encrypted there, and anything that can open that " +
                    "folder can open them.",
                read(ExportFormat.leavesVault()),
            )
            assertEquals("File names are kept as they are.", read(ExportFormat.namesKept()))
            assertEquals(
                "Keep DarkChamber open — locking the vault or leaving the app stops the export.",
                read(ExportFormat.keepOpen(ExportState.Writing(1, 1, 0, 1))),
            )
            assertEquals("Cancel", read(ExportFormat.cancel()))
            assertEquals("Save to…", read(ExportFormat.saveTo()))
            assertEquals("Export", read(ExportFormat.exportAction()))
        }

    private fun asking(
        files: Int = 5,
        notCleaned: Int = 1,
        couldNotClean: Int = 2,
        unverified: Int = 3,
        unreadable: Int = 4,
        needsUpdate: Int = 5,
        removeDetails: Boolean = true,
    ) = ExportState.Asking(
        files = files,
        onlyName = null,
        checking = false,
        checked = files,
        found = emptySet(),
        notCleaned = notCleaned,
        couldNotClean = couldNotClean,
        unverified = unverified,
        unreadable = unreadable,
        removeDetails = removeDetails,
        exportUncleanable = false,
        toExport = 1,
        needsUpdate = needsUpdate,
    )

    private suspend fun notes(asking: ExportState.Asking): List<String> =
        ExportFormat.dialogNotes(asking).map { it.resolve() }

    @Test
    fun with_cleaning_on_the_dialog_counts_each_kind_of_file_in_order() =
        runTest {
            assertEquals(
                listOf(
                    "1 file will be exported as it is stored — its details aren't cleaned.",
                    "2 files couldn't be cleaned.",
                    "3 files couldn't be verified and won't be exported. They may have changed since they were saved.",
                    "5 files were saved by a newer version of DarkChamber and won't be exported. " +
                        "Update the app to export them.",
                    "4 files couldn't be read and won't be exported.",
                ),
                notes(asking(files = 20)),
            )
        }

    @Test
    fun with_cleaning_off_the_details_go_with_the_export_and_only_what_cannot_leave_is_counted() =
        runTest {
            assertEquals(
                listOf(
                    "Every detail goes with the export, location and camera included.",
                    "3 files couldn't be verified and won't be exported. They may have changed since they were saved.",
                    "5 files were saved by a newer version of DarkChamber and won't be exported. " +
                        "Update the app to export them.",
                    "4 files couldn't be read and won't be exported.",
                ),
                notes(asking(files = 20, removeDetails = false)),
            )
        }

    @Test
    fun the_dialog_counts_nothing_there_is_none_of_and_speaks_of_a_one_file_export_as_this_file() =
        runTest {
            assertEquals(
                emptyList(),
                notes(asking(notCleaned = 0, couldNotClean = 0, unverified = 0, unreadable = 0, needsUpdate = 0)),
            )
            assertEquals(
                listOf("This file couldn't be read, so it can't be exported."),
                notes(
                    asking(
                        files = 1,
                        notCleaned = 0,
                        couldNotClean = 0,
                        unverified = 0,
                        unreadable = 1,
                        needsUpdate = 0,
                    ),
                ),
            )
        }

    @Test
    fun each_kind_of_detail_found_has_its_own_name() =
        runTest {
            val names =
                mapOf(
                    ExportDetail.Location to "Location",
                    ExportDetail.CameraMakeModel to "Camera make and model",
                    ExportDetail.DateTaken to "Date taken",
                    ExportDetail.Software to "Software",
                    ExportDetail.OwnerSerial to "Owner or serial number",
                    ExportDetail.ExtraImages to "Extra images",
                    ExportDetail.Other to "Other details",
                )
            assertEquals(ExportDetail.entries.toSet(), names.keys, "a kind with no name here")
            for ((category, name) in names) assertEquals(name, read(ExportFormat.category(category)))
        }

    @Test
    fun checking_counts_the_files_or_names_the_one() =
        runTest {
            assertEquals("Checking 3 of 12 files…", read(ExportFormat.checking(3, 12)))
            // The noun agrees with the whole, not with how far it has got.
            assertEquals("Checking 1 of 12 files…", read(ExportFormat.checking(1, 12)))
            assertEquals("Checking the file…", read(ExportFormat.checking(0, 1)))
        }

    @Test
    fun files_left_as_stored_are_said_so_for_the_one_file_or_counted() =
        runTest {
            assertEquals(
                "This file will be exported as it is stored — its details aren't cleaned.",
                read(ExportFormat.notCleaned(1, files = 1)),
            )
            assertEquals(
                "1 file will be exported as it is stored — its details aren't cleaned.",
                read(ExportFormat.notCleaned(1, files = 5)),
            )
            assertEquals(
                "4 files will be exported as they are stored — their details aren't cleaned.",
                read(ExportFormat.notCleaned(4, files = 5)),
            )
            assertNull(ExportFormat.notCleaned(0, files = 5))
        }

    @Test
    fun files_that_could_not_be_cleaned_name_no_cause_and_offer_a_choice() =
        runTest {
            assertEquals("This file couldn't be cleaned.", read(ExportFormat.couldNotClean(1, files = 1)))
            assertEquals("1 file couldn't be cleaned.", read(ExportFormat.couldNotClean(1, files = 5)))
            assertEquals("2 files couldn't be cleaned.", read(ExportFormat.couldNotClean(2, files = 5)))
            assertNull(ExportFormat.couldNotClean(0, files = 5))
            assertEquals("Skip it", read(ExportFormat.skipUncleanable(1)))
            assertEquals("Skip them", read(ExportFormat.skipUncleanable(2)))
            assertEquals("Export it as stored", read(ExportFormat.exportUncleanable(1)))
            assertEquals("Export them as stored", read(ExportFormat.exportUncleanable(2)))
        }

    @Test
    fun files_that_failed_their_check_while_being_planned_may_have_changed() =
        runTest {
            assertEquals(
                "This file couldn't be verified, so it can't be exported. It may have changed since it was saved.",
                read(ExportFormat.unverifiedBefore(1, files = 1)),
            )
            assertEquals(
                "1 file couldn't be verified and won't be exported. It may have changed since it was saved.",
                read(ExportFormat.unverifiedBefore(1, files = 5)),
            )
            assertEquals(
                "2 files couldn't be verified and won't be exported. They may have changed since they were saved.",
                read(ExportFormat.unverifiedBefore(2, files = 5)),
            )
            assertNull(ExportFormat.unverifiedBefore(0, files = 5))
        }

    @Test
    fun files_that_could_not_be_read_while_being_planned_name_no_cause() =
        runTest {
            assertEquals(
                "This file couldn't be read, so it can't be exported.",
                read(ExportFormat.unreadableBefore(1, files = 1)),
            )
            assertEquals(
                "1 file couldn't be read and won't be exported.",
                read(ExportFormat.unreadableBefore(1, files = 5)),
            )
            assertEquals(
                "2 files couldn't be read and won't be exported.",
                read(ExportFormat.unreadableBefore(2, files = 5)),
            )
            assertNull(ExportFormat.unreadableBefore(0, files = 5))
        }

    @Test
    fun files_saved_by_a_newer_version_ask_for_the_app_to_be_updated() =
        runTest {
            assertEquals(
                "This file was saved by a newer version of DarkChamber. Update the app to export it.",
                read(ExportFormat.needsUpdateBefore(1, files = 1)),
            )
            assertEquals(
                "1 file was saved by a newer version of DarkChamber and won't be exported. " +
                    "Update the app to export it.",
                read(ExportFormat.needsUpdateBefore(1, files = 5)),
            )
            assertEquals(
                "2 files were saved by a newer version of DarkChamber and won't be exported. " +
                    "Update the app to export them.",
                read(ExportFormat.needsUpdateBefore(2, files = 5)),
            )
            assertNull(ExportFormat.needsUpdateBefore(0, files = 5))
        }

    private fun writing(
        file: Int,
        files: Int,
    ) = ExportState.Writing(file, files, written = 10, total = 100)

    @Test
    fun progress_counts_the_files_or_names_the_one() =
        runTest {
            assertEquals("Exporting 3 of 12 files…", read(ExportFormat.exporting(writing(3, 12))))
            assertEquals("Exporting 1 of 12 files…", read(ExportFormat.exporting(writing(1, 12))))
            assertEquals("Exporting the file…", read(ExportFormat.exporting(writing(1, 1))))
        }

    @Test
    fun the_stop_lines_read_as_written() =
        runTest {
            assertEquals("Stop", read(ExportFormat.stop()))
            assertEquals("Stopping…", read(ExportFormat.stopping()))
            val saving = writing(1, 3)
            assertEquals("Stop the export?", read(ExportFormat.stopQuestion(saving)))
            // True even when the place it was going to refuses to delete what was written.
            assertEquals(
                "The file being saved now won't be finished. Files already saved stay where they are.",
                read(ExportFormat.stopExplanation(saving)),
            )
            assertEquals("Stop export", read(ExportFormat.stopConfirm(saving)))
            assertEquals("Keep exporting", read(ExportFormat.keepExporting(saving)))
            assertEquals("Done", read(ExportFormat.done()))
        }

    private fun result(
        exported: Int = 0,
        skipped: Int = 0,
        unverified: Int = 0,
        outOfSpace: Int = 0,
        couldNotExport: Int = 0,
        notFinished: Int = 0,
        needsUpdate: Int = 0,
    ) = ExportState.Done(exported, skipped, unverified, outOfSpace, couldNotExport, notFinished, needsUpdate)

    private suspend fun lines(result: ExportState.Done): List<String> =
        ExportFormat.resultLines(result).map { it.resolve() }

    @Test
    fun the_result_is_finished_unless_files_were_left_unfinished() =
        runTest {
            assertEquals("Export finished", read(ExportFormat.resultTitle(result(exported = 3, couldNotExport = 1))))
            assertEquals("Export stopped", read(ExportFormat.resultTitle(result(exported = 3, notFinished = 1))))
        }

    @Test
    fun a_result_with_everything_exported_says_only_that() =
        runTest {
            assertEquals(listOf("12 files exported."), lines(result(exported = 12)))
            assertEquals(listOf("1 file exported."), lines(result(exported = 1)))
        }

    @Test
    fun a_result_counts_every_kind_of_file_not_exported_in_order() =
        runTest {
            assertEquals(
                listOf(
                    "3 files exported.",
                    "2 files skipped — they couldn't be cleaned.",
                    "3 files couldn't be verified, so they weren't exported. " +
                        "They may have changed since they were saved.",
                    "6 files weren't exported — they were saved by a newer version of DarkChamber. " +
                        "Update the app to export them.",
                    "2 files weren't exported — there wasn't enough space for them.",
                    "4 files couldn't be exported.",
                    "5 files weren't exported — the export was stopped.",
                ),
                lines(
                    result(
                        exported = 3,
                        skipped = 2,
                        unverified = 3,
                        outOfSpace = 2,
                        couldNotExport = 4,
                        notFinished = 5,
                        needsUpdate = 6,
                    ),
                ),
            )
        }

    /** Every line the export can show, over every branch: one file and several, each count's forms, each outcome. */
    private fun everyLine(): List<Copy> {
        val counted =
            listOf(1, 2).flatMap { count ->
                listOf(1, 5).flatMap { files ->
                    listOfNotNull(
                        ExportFormat.notCleaned(count, files),
                        ExportFormat.couldNotClean(count, files),
                        ExportFormat.unverifiedBefore(count, files),
                        ExportFormat.unreadableBefore(count, files),
                        ExportFormat.needsUpdateBefore(count, files),
                    )
                } + listOf(ExportFormat.skipUncleanable(count), ExportFormat.exportUncleanable(count))
            }
        val outcomes =
            listOf(0, 1, 2).flatMap { n ->
                val every = result(n, n, n, n, n, n, n)
                ExportFormat.resultLines(every) + ExportFormat.resultTitle(every)
            }
        return counted + outcomes + ExportDetail.entries.map(ExportFormat::category) +
            listOf(
                ExportFormat.title(1, "photo.jpg"),
                ExportFormat.title(5, null),
                ExportFormat.removeDetails(),
                ExportFormat.found(),
                ExportFormat.nothingFound(),
                ExportFormat.checking(1, 1),
                ExportFormat.checking(1, 5),
                ExportFormat.detailsKept(),
                ExportFormat.leavesVault(),
                ExportFormat.namesKept(),
                ExportFormat.keepOpen(ExportState.Writing(1, 1, 0, 1)),
                ExportFormat.saveTo(),
                ExportFormat.exporting(ExportState.Writing(1, 1, 0, 1)),
                ExportFormat.exporting(ExportState.Writing(1, 5, 0, 1)),
                ExportFormat.stop(),
                ExportFormat.stopping(),
                ExportFormat.stopQuestion(ExportState.Writing(1, 1, 0, 1)),
                ExportFormat.stopExplanation(ExportState.Writing(1, 1, 0, 1)),
                ExportFormat.stopConfirm(ExportState.Writing(1, 1, 0, 1)),
                ExportFormat.keepExporting(ExportState.Writing(1, 1, 0, 1)),
            )
    }

    @Test
    fun no_line_claims_more_than_the_export_does() =
        runTest {
            for (line in everyLine()) {
                assertSaysNone(
                    line.resolve(),
                    // The cleaning removes the kinds it lists, never everything, and the vault's protection ends at
                    // its edge.
                    "all metadata",
                    "all details",
                    "anonymous",
                    "untraceable",
                    "private",
                    "safe",
                    "secure",
                    // A stopped or failed file is not finished; the place it went may refuse to delete it.
                    "deleted",
                    "nothing left",
                    "for good",
                    "erase",
                    "permanent",
                    // A failed check cannot tell tampering from decay.
                    "tamper",
                    "corrupt",
                    // The place being saved to may be another drive.
                    "your phone",
                )
            }
        }

    @Test
    fun a_result_says_one_file_of_each_kind_in_the_singular() =
        runTest {
            assertEquals(
                listOf(
                    "No files were exported.",
                    "1 file skipped — it couldn't be cleaned.",
                    "1 file couldn't be verified, so it wasn't exported. It may have changed since it was saved.",
                    "1 file wasn't exported — it was saved by a newer version of DarkChamber. " +
                        "Update the app to export it.",
                    "1 file wasn't exported — there wasn't enough space for it.",
                    "1 file couldn't be exported.",
                    "1 file wasn't exported — the export was stopped.",
                ),
                lines(
                    result(
                        skipped = 1,
                        unverified = 1,
                        outOfSpace = 1,
                        couldNotExport = 1,
                        notFinished = 1,
                        needsUpdate = 1,
                    ),
                ),
            )
        }
}
