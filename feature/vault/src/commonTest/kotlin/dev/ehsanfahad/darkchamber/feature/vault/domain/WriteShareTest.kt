package dev.ehsanfahad.darkchamber.feature.vault.domain

import dev.ehsanfahad.darkchamber.core.model.NotSavedKind
import dev.ehsanfahad.darkchamber.core.model.NotSavedReason
import dev.ehsanfahad.darkchamber.core.model.NotSavedReporter
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.scrub.ScrubEdit
import dev.ehsanfahad.darkchamber.core.scrub.ScrubFormat
import dev.ehsanfahad.darkchamber.core.scrub.ScrubPlan
import dev.ehsanfahad.darkchamber.feature.vault.DiskFull
import dev.ehsanfahad.darkchamber.feature.vault.FakeExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.FakePendingShare
import dev.ehsanfahad.darkchamber.feature.vault.FakeVaultItems
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * [WriteShare]: a share's copies are written by the export's own write — cleaned or as stored, each read whole through
 * the vault — and the share may be handed over only when every planned copy was written. Any other ending gives the
 * share up: its copies are deleted, none is handed to another app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WriteShareTest {
    private val photoId = byteArrayOf(1)
    private val notesId = byteArrayOf(2)
    private val photo = ByteArray(1000) { (it % 251).toByte() }
    private val notes = ByteArray(300) { (it % 7 + 1).toByte() }

    /** Drops bytes 100 until 200. */
    private val photoPlan = ScrubPlan(ScrubFormat.Png, listOf(ScrubEdit(100, 200, ByteArray(0))), emptySet())
    private val cleanedPhoto = photo.copyOfRange(0, 100) + photo.copyOfRange(200, 1000)

    private val photoEntry = ExportEntry(photoId.copyOf(), ExportItem("photo.png", "image/png"), 1000, photoPlan)

    /** Left as stored: no plan. */
    private val notesEntry = ExportEntry(notesId.copyOf(), ExportItem("notes.txt", "text/plain"), 300, null)

    private fun bytesOf(id: ByteArray): ByteArray = if (id.contentEquals(photoId)) photo else notes

    /** The vault writing an item's plaintext in pieces, as the codec releases chunks. */
    private fun writeInPieces(
        bytes: ByteArray,
        sink: RawSink,
    ) {
        var at = 0
        while (at < bytes.size) {
            val end = minOf(at + 128, bytes.size)
            val buffer = Buffer().apply { write(bytes, at, end) }
            sink.write(buffer, buffer.size)
            at = end
        }
    }

    /** A vault that reads every item whole — except [failing], which writes half and answers [error]. */
    private fun vault(
        failing: ByteArray? = null,
        error: VaultError = VaultError.Stopped,
        meanwhile: () -> Unit = {},
    ): FakeVaultItems =
        FakeVaultItems(
            onOpenWanted = { id, sink, _ ->
                val bytes = bytesOf(id)
                if (failing != null && id.contentEquals(failing)) {
                    writeInPieces(bytes.copyOf(bytes.size / 2), sink)
                    meanwhile()
                    Outcome.Err(error)
                } else {
                    // As the vault does: a write the destination refused comes back as the read's Io.
                    try {
                        writeInPieces(bytes, sink)
                        Outcome.Ok(Unit)
                    } catch (e: IOException) {
                        Outcome.Err(VaultError.Io(e))
                    }
                }
            },
        )

    private val reports = mutableListOf<Triple<NotSavedKind, NotSavedReason, Int>>()
    private val reporter = NotSavedReporter { kind, reason, count -> reports += Triple(kind, reason, count) }
    private var userStop = false

    private suspend fun TestScope.write(
        items: FakeVaultItems,
        share: FakePendingShare,
        entries: List<ExportEntry> = listOf(photoEntry, notesEntry),
    ): ShareWritten =
        WriteShare(items, reporter, UnconfinedTestDispatcher(testScheduler))(
            entries,
            share,
            userStopped = { userStop },
        )

    @Test
    fun every_copy_written_makes_the_share_ready_to_hand_over() =
        runTest {
            val share = FakePendingShare()

            val written = write(vault(), share)

            val ready = assertIs<ShareWritten.Ready>(written)
            assertEquals(2, ready.result.exported)
            assertContentEquals(cleanedPhoto, share.destination.file("photo.png").bytes)
            assertContentEquals(notes, share.destination.file("notes.txt").bytes)
            assertEquals(0, share.discards, "a ready share keeps its copies")
            assertEquals(0, share.shares + share.opens, "writing hands nothing over")
        }

    /**
     * Each way a copy can end unwritten — a failed check, a full disk, a copy that could not be made, a write the
     * destination refused — gives the whole share up, the copies already written included: half a share is not what
     * the user asked to send.
     */
    @Test
    fun any_copy_not_written_gives_the_whole_share_up() =
        runTest {
            val notMade = VaultError.Io(IllegalStateException("the copy's folder could not be made"))
            val cases =
                listOf(
                    "a failed check" to (vault(notesId, VaultError.Crypto.IntegrityFailure) to FakeExportDestination()),
                    "a full disk" to
                        (vault() to FakeExportDestination(writeFailures = mapOf("notes.txt" to (10L to DiskFull())))),
                    "a copy not made" to
                        (vault() to FakeExportDestination(createFailures = mapOf("notes.txt" to notMade))),
                )
            for ((case, setup) in cases) {
                val (items, destination) = setup
                val share = FakePendingShare(destination)

                val written = write(items, share)

                assertIs<ShareWritten.Discarded>(written, case)
                assertEquals(1, written.result.exported, "$case: the photo was written before")
                assertEquals(1, share.discards, case)
            }
        }

    /** A stop the user pressed gives the share up; its screen says so, so nothing is reported for later. */
    @Test
    fun a_stop_gives_the_share_up() =
        runTest {
            val share = FakePendingShare()

            val written = write(vault(notesId, meanwhile = { userStop = true }), share)

            assertIs<ShareWritten.Discarded>(written)
            assertEquals(1, share.discards)
            assertTrue(reports.isEmpty())
        }

    /** A lock gives the share up, whichever copy it lands in — one being cleaned, or one left as stored. */
    @Test
    fun a_lock_gives_the_share_up_in_a_cleaned_copy_or_one_left_as_stored() =
        runTest {
            for (locked in listOf(photoEntry, notesEntry)) {
                val share = FakePendingShare()
                val entries = listOf(locked, if (locked == photoEntry) notesEntry else photoEntry)

                val written = write(vault(locked.id), share, entries)

                assertIs<ShareWritten.Discarded>(written, locked.item.name)
                assertEquals(1, share.discards, locked.item.name)
                assertEquals(listOf(locked.item.name), share.destination.asked, "no copy after the lock")
            }
        }

    /** The screen going (its job ended mid-write) gives the share up too, and the ending is not swallowed. */
    @Test
    fun the_screen_going_gives_the_share_up() =
        runTest {
            val share = FakePendingShare()
            lateinit var job: Job
            val items = vault(photoId, meanwhile = { job.cancel() })
            job = launch { write(items, share) }
            advanceUntilIdle()

            assertTrue(job.isCancelled)
            assertEquals(1, share.discards)
        }

    // What a lock leaves to be told on the next unlock.

    /**
     * A lock takes the share's screen with it, so the next unlock tells it — once, as a share: nothing was shared,
     * however many copies were written before (all are deleted). The count is the files the share planned.
     */
    @Test
    fun a_lock_is_reported_once_as_a_share() =
        runTest {
            write(vault(notesId), FakePendingShare())

            assertEquals(listOf(Triple(NotSavedKind.Share, NotSavedReason.Locked, 2)), reports)
        }

    /** Failures met before the lock are not told apart: nothing left either way, and the one line says so. */
    @Test
    fun a_lock_after_failures_is_still_one_share_line() =
        runTest {
            val destination = FakeExportDestination(createFailures = mapOf("photo.png" to VaultError.Storage.Full))

            write(vault(notesId), FakePendingShare(destination))

            assertEquals(listOf(Triple(NotSavedKind.Share, NotSavedReason.Locked, 2)), reports)
        }

    @Test
    fun the_screen_going_is_reported_as_a_share_too() =
        runTest {
            lateinit var job: Job
            val items = vault(photoId, meanwhile = { job.cancel() })
            job = launch { write(items, FakePendingShare()) }
            advanceUntilIdle()

            assertEquals(listOf(Triple(NotSavedKind.Share, NotSavedReason.Locked, 2)), reports)
        }

    /** Failures with the screen still there are its to tell; nothing waits for the next unlock. */
    @Test
    fun failures_without_a_lock_are_not_reported_for_later() =
        runTest {
            write(vault(notesId, VaultError.Crypto.IntegrityFailure), FakePendingShare())

            assertTrue(reports.isEmpty())
        }

    /** A share with nothing to write has nothing to hand over. */
    @Test
    fun a_share_of_nothing_is_not_ready() =
        runTest {
            val share = FakePendingShare()

            val written = write(vault(), share, entries = emptyList())

            assertIs<ShareWritten.Discarded>(written)
            assertEquals(1, share.discards)
        }
}
