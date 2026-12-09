package dev.ehsanfahad.darkchamber.app.ui

import dev.ehsanfahad.darkchamber.app.root.NotSavedRecord
import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.model.NotSavedKind
import dev.ehsanfahad.darkchamber.core.model.NotSavedReason
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What the notice says. Written from the failure path: each line names the cause its reason stands
 * for and nothing else, because the code knows that much and no more. Every expectation is the
 * English a user reads, resolved from the module's resources.
 */
class NotSavedFormatTest : ResourceTest() {
    private suspend fun lines(vararg reports: Triple<NotSavedKind, NotSavedReason, Int>): List<String> {
        val record = NotSavedRecord()
        for ((kind, reason, count) in reports) record.report(kind, reason, count)
        return notSavedLines(record.summary.value).resolved()
    }

    private suspend fun List<Copy>.resolved(): List<String> = map { it.resolve() }

    /** The reasons a photo or video can be reported with; a failed check is an export's alone. */
    private val captureReasons = NotSavedReason.entries - NotSavedReason.CouldNotVerify

    /** The reasons an export can be reported with; a short recording and an unfiled save are the camera's. */
    private val exportReasons =
        listOf(
            NotSavedReason.Locked,
            NotSavedReason.OutOfSpace,
            NotSavedReason.CouldNotSave,
            NotSavedReason.CouldNotVerify,
        )

    /**
     * Never over the camera: it says its own problems on its own line, and a notice there would sit
     * on the shutter row. Something lost while a camera is open waits until it closes.
     */
    @Test
    fun the_notice_waits_while_the_camera_is_in_front() =
        runTest {
            val record = NotSavedRecord().apply { report(NotSavedKind.Video, NotSavedReason.Locked, 1) }

            assertEquals(emptyList(), notSavedNoticeLines(cameraInFront = true, record.summary.value))
            assertEquals(
                notSavedLines(record.summary.value).resolved(),
                notSavedNoticeLines(cameraInFront = false, record.summary.value).resolved(),
            )
        }

    @Test
    fun nothing_to_report_says_nothing() =
        runTest {
            assertEquals(emptyList(), lines())
        }

    @Test
    fun a_lock_names_the_lock() =
        runTest {
            assertEquals(
                listOf("1 video wasn't saved because the vault locked."),
                lines(Triple(NotSavedKind.Video, NotSavedReason.Locked, 1)),
            )
            assertEquals(
                listOf("2 photos and 1 video weren't saved because the vault locked."),
                lines(
                    Triple(NotSavedKind.Photo, NotSavedReason.Locked, 2),
                    Triple(NotSavedKind.Video, NotSavedReason.Locked, 1),
                ),
            )
        }

    @Test
    fun each_reason_reads_in_the_singular_and_the_plural() =
        runTest {
            val expected =
                mapOf(
                    NotSavedReason.Locked to (
                        "1 photo wasn't saved because the vault locked." to
                            "3 photos weren't saved because the vault locked."
                    ),
                    NotSavedReason.OutOfSpace to (
                        "1 photo wasn't saved — your phone ran out of space." to
                            "3 photos weren't saved — your phone ran out of space."
                    ),
                    NotSavedReason.TooShort to (
                        "1 photo was too short to save." to
                            "3 photos were too short to save."
                    ),
                    NotSavedReason.CouldNotSave to (
                        "1 photo couldn't be saved." to
                            "3 photos couldn't be saved."
                    ),
                    NotSavedReason.SavedUnfiled to (
                        "1 photo was saved to Unfiled — its album was deleted." to
                            "3 photos were saved to Unfiled — their album was deleted."
                    ),
                )
            assertEquals(captureReasons.toSet(), expected.keys, "every reason has its line")
            for ((reason, forms) in expected) {
                assertEquals(listOf(forms.first), lines(Triple(NotSavedKind.Photo, reason, 1)), "$reason, one")
                assertEquals(listOf(forms.second), lines(Triple(NotSavedKind.Photo, reason, 3)), "$reason, several")
            }
        }

    /**
     * Every reason is a whole sentence in three forms — photos only, videos only, and both — so each
     * form of each reason is read here: a sentence nobody reads can drift without a test noticing.
     */
    @Test
    fun each_reason_reads_for_videos_and_for_photos_and_videos_together() =
        runTest {
            val expected =
                mapOf(
                    NotSavedReason.Locked to
                        Triple(
                            "1 video wasn't saved because the vault locked.",
                            "3 videos weren't saved because the vault locked.",
                            "2 photos and 1 video weren't saved because the vault locked.",
                        ),
                    NotSavedReason.OutOfSpace to
                        Triple(
                            "1 video wasn't saved — your phone ran out of space.",
                            "3 videos weren't saved — your phone ran out of space.",
                            "2 photos and 1 video weren't saved — your phone ran out of space.",
                        ),
                    NotSavedReason.TooShort to
                        Triple(
                            "1 video was too short to save.",
                            "3 videos were too short to save.",
                            "2 photos and 1 video were too short to save.",
                        ),
                    NotSavedReason.CouldNotSave to
                        Triple(
                            "1 video couldn't be saved.",
                            "3 videos couldn't be saved.",
                            "2 photos and 1 video couldn't be saved.",
                        ),
                    NotSavedReason.SavedUnfiled to
                        Triple(
                            "1 video was saved to Unfiled — its album was deleted.",
                            "3 videos were saved to Unfiled — their album was deleted.",
                            "2 photos and 1 video were saved to Unfiled — their album was deleted.",
                        ),
                )
            assertEquals(captureReasons.toSet(), expected.keys, "every reason has its lines")
            for ((reason, forms) in expected) {
                assertEquals(listOf(forms.first), lines(Triple(NotSavedKind.Video, reason, 1)), "$reason, one video")
                assertEquals(listOf(forms.second), lines(Triple(NotSavedKind.Video, reason, 3)), "$reason, videos")
                assertEquals(
                    listOf(forms.third),
                    lines(Triple(NotSavedKind.Photo, reason, 2), Triple(NotSavedKind.Video, reason, 1)),
                    "$reason, both",
                )
            }
        }

    /** One photo and one video are two things: the verb follows the total, not the last count. */
    @Test
    fun the_verb_agrees_with_everything_the_line_counts() =
        runTest {
            assertEquals(
                "1 photo and 1 video couldn't be saved.",
                lines(
                    Triple(NotSavedKind.Photo, NotSavedReason.CouldNotSave, 1),
                    Triple(NotSavedKind.Video, NotSavedReason.CouldNotSave, 1),
                ).single(),
            )
            assertEquals(
                "1 photo and 1 video were too short to save.",
                lines(
                    Triple(NotSavedKind.Photo, NotSavedReason.TooShort, 1),
                    Triple(NotSavedKind.Video, NotSavedReason.TooShort, 1),
                ).single(),
            )
        }

    @Test
    fun several_reasons_give_one_line_each_in_a_fixed_order() =
        runTest {
            assertEquals(
                listOf(
                    "1 video wasn't saved because the vault locked.",
                    "1 video wasn't saved — your phone ran out of space.",
                    "1 photo couldn't be saved.",
                ),
                lines(
                    Triple(NotSavedKind.Photo, NotSavedReason.CouldNotSave, 1),
                    Triple(NotSavedKind.Video, NotSavedReason.OutOfSpace, 1),
                    Triple(NotSavedKind.Video, NotSavedReason.Locked, 1),
                ),
            )
        }

    /**
     * **No line borrows another reason's cause.** A full disk must never be blamed on a lock, a
     * generic failure must name nothing, and a short clip is not a space problem.
     */
    @Test
    fun no_line_names_a_cause_other_than_its_own() =
        runTest {
            val causeWords =
                mapOf(
                    NotSavedReason.Locked to "locked",
                    NotSavedReason.OutOfSpace to "space",
                    NotSavedReason.TooShort to "short",
                    NotSavedReason.SavedUnfiled to "deleted",
                )
            // Every form of every reason: photos only, videos only, and both, each in one and many.
            for (reason in captureReasons) {
                for (count in listOf(1, 2)) {
                    val forms =
                        listOf(
                            lines(Triple(NotSavedKind.Photo, reason, count)),
                            lines(Triple(NotSavedKind.Video, reason, count)),
                            lines(Triple(NotSavedKind.Photo, reason, count), Triple(NotSavedKind.Video, reason, count)),
                        )
                    for (line in forms.map { it.single() }) {
                        for ((other, word) in causeWords) {
                            if (other != reason) assertFalse(word in line, "$reason borrows '$word': $line")
                        }
                    }
                }
            }
        }

    @Test
    fun no_line_promises_more_than_the_code_does() =
        runTest {
            for (reason in captureReasons) {
                for (count in listOf(1, 2)) {
                    val line =
                        lines(Triple(NotSavedKind.Photo, reason, count), Triple(NotSavedKind.Video, reason, count))
                            .single()
                            .lowercase()
                    for (claim in listOf("silent", "wiped", "erased", "deleted from your phone", "recover")) {
                        assertFalse(claim in line, "'$claim' in: $line")
                    }
                    assertTrue(line.endsWith("."), line)
                }
            }
        }

    @Test
    fun each_export_reason_reads_in_the_singular_and_the_plural() =
        runTest {
            val expected =
                mapOf(
                    NotSavedReason.Locked to (
                        "The export stopped when the vault locked — 1 file wasn't finished." to
                            "The export stopped when the vault locked — 3 files weren't finished."
                    ),
                    NotSavedReason.OutOfSpace to (
                        "1 file in the export wasn't finished — there wasn't enough space for it." to
                            "3 files in the export weren't finished — there wasn't enough space for them."
                    ),
                    NotSavedReason.CouldNotSave to (
                        "1 file in the export couldn't be finished." to
                            "3 files in the export couldn't be finished."
                    ),
                    NotSavedReason.CouldNotVerify to (
                        "1 file in the export couldn't be verified, so it wasn't finished. " +
                            "It may have changed since it was saved." to
                            "3 files in the export couldn't be verified, so they weren't finished. " +
                            "They may have changed since they were saved."
                    ),
                )
            assertEquals(exportReasons.toSet(), expected.keys, "every export reason has its line")
            for ((reason, forms) in expected) {
                assertEquals(listOf(forms.first), lines(Triple(NotSavedKind.Export, reason, 1)), "$reason, one")
                assertEquals(listOf(forms.second), lines(Triple(NotSavedKind.Export, reason, 3)), "$reason, several")
            }
        }

    /**
     * Files leaving the vault are not photos arriving in it: an export's line is a sentence of its own,
     * after every camera line, never joined into "2 photos and 1 file". Its own lines keep the reasons'
     * order.
     */
    @Test
    fun an_export_is_told_in_its_own_sentences_after_the_cameras() =
        runTest {
            assertEquals(
                listOf(
                    "2 photos weren't saved because the vault locked.",
                    "1 video couldn't be saved.",
                    "The export stopped when the vault locked — 1 file wasn't finished.",
                    "4 files in the export couldn't be finished.",
                ),
                lines(
                    Triple(NotSavedKind.Export, NotSavedReason.CouldNotSave, 4),
                    Triple(NotSavedKind.Video, NotSavedReason.CouldNotSave, 1),
                    Triple(NotSavedKind.Export, NotSavedReason.Locked, 1),
                    Triple(NotSavedKind.Photo, NotSavedReason.Locked, 2),
                ),
            )
        }

    /**
     * A failed check is an export's news, a short recording and an unfiled save are the camera's. A
     * report pairing a reason with the wrong kind has no true sentence, so it shows none — rather than
     * borrowing another reason's words.
     */
    @Test
    fun a_reason_that_does_not_fit_its_kind_shows_nothing() =
        runTest {
            for (kind in listOf(NotSavedKind.Photo, NotSavedKind.Video)) {
                assertEquals(emptyList(), lines(Triple(kind, NotSavedReason.CouldNotVerify, 1)), "$kind")
            }
            for (reason in listOf(NotSavedReason.TooShort, NotSavedReason.SavedUnfiled)) {
                assertEquals(emptyList(), lines(Triple(NotSavedKind.Export, reason, 1)), "$reason")
            }
        }

    /** As for the camera: each export line names its own cause and no other. */
    @Test
    fun no_export_line_names_a_cause_other_than_its_own() =
        runTest {
            val causeWords =
                mapOf(
                    NotSavedReason.Locked to "locked",
                    NotSavedReason.OutOfSpace to "space",
                    NotSavedReason.CouldNotVerify to "verified",
                )
            for (reason in exportReasons) {
                for (count in listOf(1, 2)) {
                    val line = lines(Triple(NotSavedKind.Export, reason, count)).single()
                    for ((other, word) in causeWords) {
                        if (other != reason) assertFalse(word in line, "$reason borrows '$word': $line")
                    }
                }
            }
        }

    /**
     * Deleting a file the export had started can fail, and then part of it stays in the folder. So no
     * line may say nothing was left, that anything was removed or deleted, or that the files were
     * exported; and a failed check is never called tampering or corruption — it cannot tell. The space
     * that ran out may not be the phone's.
     */
    @Test
    fun no_export_line_claims_what_a_failed_delete_or_a_failed_check_would_make_false() =
        runTest {
            val claims =
                listOf(
                    "nothing",
                    "no file",
                    "removed",
                    "deleted",
                    "cleaned up",
                    "exported",
                    "wiped",
                    "tamper",
                    "corrupt",
                    "phone",
                )
            for (reason in exportReasons) {
                for (count in listOf(1, 2)) {
                    val line = lines(Triple(NotSavedKind.Export, reason, count)).single().lowercase()
                    for (claim in claims) assertFalse(claim in line, "'$claim' in: $line")
                    assertTrue(line.endsWith("."), line)
                }
            }
        }

    /**
     * A share a lock stopped is all or nothing: every copy it had written is given up, so its line says nothing was
     * handed over — one line, with no count to drift from what happened, after the camera's and an export's.
     */
    @Test
    fun a_share_stopped_by_a_lock_is_told_once_after_everything_else() =
        runTest {
            val share = "The vault locked before the share finished — nothing was handed to another app."
            for (count in listOf(1, 3)) {
                assertEquals(listOf(share), lines(Triple(NotSavedKind.Share, NotSavedReason.Locked, count)), "$count")
            }
            assertEquals(
                listOf(
                    "2 photos weren't saved because the vault locked.",
                    "The export stopped when the vault locked — 1 file wasn't finished.",
                    share,
                ),
                lines(
                    Triple(NotSavedKind.Share, NotSavedReason.Locked, 4),
                    Triple(NotSavedKind.Export, NotSavedReason.Locked, 1),
                    Triple(NotSavedKind.Photo, NotSavedReason.Locked, 2),
                ),
            )
        }

    /** A share is reported only for a lock; any other reason paired with it has no true sentence and shows none. */
    @Test
    fun a_share_reason_other_than_a_lock_shows_nothing() =
        runTest {
            for (reason in NotSavedReason.entries - NotSavedReason.Locked) {
                assertEquals(emptyList(), lines(Triple(NotSavedKind.Share, reason, 1)), "$reason")
            }
        }

    /** Giving copies up deletes them, and a delete can fail: the line never says they were deleted or wiped. */
    @Test
    fun the_share_line_claims_no_deletion() =
        runTest {
            val line = lines(Triple(NotSavedKind.Share, NotSavedReason.Locked, 1)).single().lowercase()
            for (claim in listOf("deleted", "removed", "wiped", "cleaned up", "securely")) {
                assertFalse(claim in line, "'$claim' in: $line")
            }
        }
}
