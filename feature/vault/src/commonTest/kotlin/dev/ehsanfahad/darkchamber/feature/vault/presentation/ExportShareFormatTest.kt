package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareKeep
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareKind
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes

/**
 * What Share and Open in… say, as the English a user reads — and, over every line and branch, what they must never
 * claim: a copy is deleted, not wiped; the time is "about", since the platform may run the deletion late; the app
 * picked keeps what it receives; nothing is promised that the code cannot keep.
 */
class ExportShareFormatTest : ResourceTest() {
    private suspend fun read(copy: Copy?): String = assertNotNull(copy, "a line").resolve()

    /** A checked dialog for [files] with a hand-off; [keepChoice] as the platform answers. */
    private fun asking(
        files: Int = 1,
        keepChoice: Boolean = true,
        keep: kotlin.time.Duration = ShareKeep.default,
        noRoom: Boolean = false,
        earlierKept: Boolean = false,
    ) = ExportState.Asking(
        files = files,
        onlyName = null,
        checking = false,
        checked = files,
        found = emptySet(),
        notCleaned = 0,
        couldNotClean = 0,
        unverified = 0,
        unreadable = 0,
        removeDetails = true,
        exportUncleanable = false,
        toExport = files,
        handsOff = true,
        keepChoice = keepChoice,
        keep = keep,
        noRoom = noRoom,
        earlierKept = earlierKept,
    )

    private val explainsKept =
        "Sharing makes a copy of each file for the app you pick. The copies are deleted about 15 minutes after you " +
            "pick it — later if Android holds DarkChamber back, and at the latest the next time you open DarkChamber."
    private val explainsSheet =
        "Sharing makes a copy of each file for the app you pick. The copies are deleted when the share sheet closes, " +
            "or the next time DarkChamber opens if it closed first."
    private val locks = "The vault locks once you pick an app."
    private val leaves =
        "Shared files leave the vault. They aren't encrypted there, and the app you pick keeps what it receives — " +
            "deleting the copies here doesn't remove it there."
    private val noReturn = "Changes you make there don't come back to the vault."

    @Test
    fun the_buttons_and_the_keep_choice_read_as_written() =
        runTest {
            assertEquals("Share", read(ExportFormat.share()))
            assertEquals("Open in…", read(ExportFormat.openIn()))
            assertEquals("Keep the copies for", read(ExportFormat.keepHeading()))
            assertEquals(
                listOf("2 minutes", "5 minutes", "15 minutes", "30 minutes"),
                ShareKeep.choices.map { read(ExportFormat.keepOption(it)) },
            )
            assertEquals("1 minute", read(ExportFormat.keepOption(1.minutes)), "the singular, should a choice need it")
        }

    /**
     * Where the time is chosen (Android), the dialog says the copies go about that long after the pick — later when
     * the platform holds the app back, at the latest when it is next opened; then that the vault locks, and that what
     * leaves is the picked app's. Open in… for one file adds that changes made there don't come back.
     */
    @Test
    fun the_notes_where_the_time_is_chosen() =
        runTest {
            val notes = ExportFormat.shareNotes(asking(files = 1, keep = 15.minutes)).map { it.resolve() }

            assertEquals(listOf(explainsKept, locks, leaves, noReturn), notes)
        }

    /** Several files: no Open in…, so no line about it. */
    @Test
    fun the_notes_for_several_files_leave_open_in_out() =
        runTest {
            val notes = ExportFormat.shareNotes(asking(files = 3, keep = 15.minutes)).map { it.resolve() }

            assertEquals(listOf(explainsKept, locks, leaves), notes)
        }

    /** Where the platform deletes the copies when its sheet closes (iOS), no time is named. */
    @Test
    fun the_notes_where_the_sheet_decides() =
        runTest {
            val notes = ExportFormat.shareNotes(asking(files = 1, keepChoice = false)).map { it.resolve() }

            assertEquals(listOf(explainsSheet, locks, leaves, noReturn), notes)
        }

    /** Copies an earlier share keeps: the time line is followed by the one saying they all go at the later time. */
    @Test
    fun the_notes_while_earlier_copies_are_kept() =
        runTest {
            val notes =
                ExportFormat.shareNotes(asking(files = 3, keep = 15.minutes, earlierKept = true)).map { it.resolve() }

            val earlier = "Copies shared earlier are now kept until the later of the two times."
            assertEquals(listOf(explainsKept, earlier, locks, leaves), notes)
        }

    /** Where the sheet decides (iOS), earlier copies wait on nothing this share chooses: no such line. */
    @Test
    fun no_earlier_copies_line_where_the_sheet_decides() =
        runTest {
            val notes = ExportFormat.shareNotes(asking(keepChoice = false, earlierKept = true)).map { it.resolve() }

            assertEquals(listOf(explainsSheet, locks, leaves, noReturn), notes)
        }

    private fun preparing(
        file: Int,
        files: Int,
        kind: ShareKind = ShareKind.Share,
    ) = ExportState.Writing(file, files, written = 10, total = 100, handOff = kind)

    /** A share's copies are prepared, not exported — for Share and Open in… alike. */
    @Test
    fun progress_while_the_copies_are_written_says_preparing() =
        runTest {
            assertEquals("Preparing 3 of 12 files…", read(ExportFormat.exporting(preparing(3, 12))))
            assertEquals("Preparing 1 of 12 files…", read(ExportFormat.exporting(preparing(1, 12))))
            assertEquals("Preparing the file…", read(ExportFormat.exporting(preparing(1, 1))))
            assertEquals("Preparing the file…", read(ExportFormat.exporting(preparing(1, 1, ShareKind.OpenIn))))
        }

    /** While a share's copies are written, leaving stops the share — and a stopped share hands nothing over. */
    @Test
    fun the_keep_open_line_for_a_share_reads_as_written() =
        runTest {
            for (kind in ShareKind.entries) {
                assertEquals(
                    "Keep DarkChamber open — locking the vault or leaving the app stops the share, and nothing is " +
                        "shared.",
                    read(ExportFormat.keepOpen(preparing(1, 2, kind))),
                    "$kind",
                )
            }
        }

    /** A stopped share hands nothing over: that much is certain, so that is all it says. */
    @Test
    fun the_stop_question_for_a_share_reads_as_written() =
        runTest {
            for (kind in ShareKind.entries) {
                val writing = preparing(1, 2, kind)
                assertEquals("Stop sharing?", read(ExportFormat.stopQuestion(writing)), "$kind")
                assertEquals("Nothing will be shared.", read(ExportFormat.stopExplanation(writing)), "$kind")
                assertEquals("Stop sharing", read(ExportFormat.stopConfirm(writing)), "$kind")
                assertEquals("Keep going", read(ExportFormat.keepExporting(writing)), "$kind")
            }
        }

    // The result: a share that was handed over locks the vault, so only one that handed nothing over has one.

    private fun gaveUp(
        kind: ShareKind = ShareKind.Share,
        nothingPicked: Boolean = false,
        unverified: Int = 0,
        outOfSpace: Int = 0,
        couldNotExport: Int = 0,
        notFinished: Int = 0,
    ) = ExportState.Done(
        exported = 0,
        skipped = 0,
        unverified = unverified,
        outOfSpace = outOfSpace,
        couldNotExport = couldNotExport,
        notFinished = notFinished,
        handOff = kind,
        nothingPicked = nothingPicked,
    )

    private suspend fun lines(done: ExportState.Done): List<String> =
        ExportFormat.resultLines(done).map { it.resolve() }

    private val nothingHanded = "Nothing was handed to another app."

    @Test
    fun a_share_given_up_is_titled_nothing_shared() =
        runTest {
            for (kind in ShareKind.entries) {
                assertEquals("Nothing shared", read(ExportFormat.resultTitle(gaveUp(kind, nothingPicked = true))))
                assertEquals("Nothing shared", read(ExportFormat.resultTitle(gaveUp(kind, notFinished = 2))))
            }
        }

    /** Every copy was written and no app was picked: that is the cause, and nothing left. */
    @Test
    fun no_pick_says_so() =
        runTest {
            assertEquals(listOf("No app was picked.", nothingHanded), lines(gaveUp(nothingPicked = true)))
        }

    @Test
    fun a_stop_says_so() =
        runTest {
            assertEquals(listOf("The share was stopped.", nothingHanded), lines(gaveUp(notFinished = 3)))
        }

    /**
     * A share that failed names each cause it met, counted — never as files "exported" or "not exported", since a
     * share hands all its files over or none of them.
     */
    @Test
    fun the_causes_of_a_failed_share_are_counted_and_nothing_left() =
        runTest {
            assertEquals(
                listOf(
                    "1 file couldn't be verified. It may have changed since it was saved.",
                    "There wasn't enough space for the copies.",
                    "1 file couldn't be prepared.",
                    nothingHanded,
                ),
                lines(gaveUp(unverified = 1, outOfSpace = 1, couldNotExport = 1)),
            )
            assertEquals(
                listOf(
                    "2 files couldn't be verified. They may have changed since they were saved.",
                    "3 files couldn't be prepared.",
                    nothingHanded,
                ),
                lines(gaveUp(unverified = 2, couldNotExport = 3)),
            )
            // One cause alone: no line for a cause that did not happen.
            assertEquals(
                listOf("There wasn't enough space for the copies.", nothingHanded),
                lines(gaveUp(outOfSpace = 2)),
            )
        }

    /** Every line a share can show, over its branches. */
    private fun everyShareLine(): List<Copy> {
        val dialogs =
            listOf(1, 3).flatMap { files ->
                listOf(true, false).flatMap { keepChoice ->
                    listOf(true, false).flatMap { earlier ->
                        ExportFormat.shareNotes(asking(files = files, keepChoice = keepChoice, earlierKept = earlier))
                    }
                }
            }
        val writings =
            ShareKind.entries.flatMap { kind ->
                listOf(1, 3).map { files -> ExportState.Writing(1, files, 0, 1, handOff = kind) }
            }
        val writingLines =
            writings.flatMap {
                listOf(
                    ExportFormat.exporting(it),
                    ExportFormat.keepOpen(it),
                    ExportFormat.stopQuestion(it),
                    ExportFormat.stopExplanation(it),
                    ExportFormat.stopConfirm(it),
                    ExportFormat.keepExporting(it),
                )
            }
        val results =
            listOf(
                gaveUp(nothingPicked = true),
                gaveUp(notFinished = 1),
                gaveUp(unverified = 1, outOfSpace = 1, couldNotExport = 1),
                gaveUp(unverified = 2, outOfSpace = 2, couldNotExport = 2),
            ).flatMap { ExportFormat.resultLines(it) + ExportFormat.resultTitle(it) }
        val fixed =
            listOfNotNull(
                ExportFormat.share(),
                ExportFormat.openIn(),
                ExportFormat.keepHeading(),
                ExportFormat.noRoom(asking(noRoom = true)),
            ) + ShareKeep.choices.map(ExportFormat::keepOption)
        return dialogs + writingLines + results + fixed
    }

    /**
     * Nothing a share says may promise more than the code keeps: a copy is deleted, not wiped; the deletion runs about
     * on time, not exactly; the app picked keeps what it gets; a failed check cannot tell tampering from decay; and a
     * share is all or nothing, so nothing is called exported.
     */
    @Test
    fun no_share_line_claims_more_than_the_code_does() =
        runTest {
            val claims =
                listOf(
                    "wipe",
                    "erase",
                    "securely",
                    "permanent",
                    "for good",
                    "exactly",
                    "can't keep",
                    "cannot keep",
                    "can't copy",
                    "tamper",
                    "corrupt",
                    "exported",
                    "private",
                    "safe",
                    "secure",
                )
            for (copy in everyShareLine()) {
                val line = copy.resolve().lowercase()
                for (claim in claims) assertFalse(claim in line, "'$claim' in: $line")
            }
        }

    @Test
    fun not_enough_room_is_said_only_when_so() =
        runTest {
            assertEquals(
                "There isn't enough free space for the copies, so nothing was written. Free some space, or share " +
                    "fewer files.",
                read(ExportFormat.noRoom(asking(noRoom = true))),
            )
            assertNull(ExportFormat.noRoom(asking(noRoom = false)))
        }
}
