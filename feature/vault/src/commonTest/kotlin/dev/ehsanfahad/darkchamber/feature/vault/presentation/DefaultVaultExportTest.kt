package dev.ehsanfahad.darkchamber.feature.vault.presentation

import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import dev.ehsanfahad.darkchamber.core.model.NotSavedReporter
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.feature.vault.BytesRangeReader
import dev.ehsanfahad.darkchamber.feature.vault.FakeExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.FakeExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.FakeVaultItems
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDetail
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.data.RangeReaderPlanSource
import dev.ehsanfahad.darkchamber.feature.vault.domain.ExportCandidate
import dev.ehsanfahad.darkchamber.feature.vault.domain.PlanExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.PlanSource
import dev.ehsanfahad.darkchamber.feature.vault.domain.WriteExport
import dev.ehsanfahad.darkchamber.feature.vault.png
import dev.ehsanfahad.darkchamber.feature.vault.text
import dev.ehsanfahad.darkchamber.feature.vault.time
import dev.ehsanfahad.darkchamber.feature.vault.unknownCritical
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** [DefaultVaultExport]: one screen's export, from the dialog's check to the result. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultVaultExportTest {
    private val photo = png(text("Author", "Jane"), time)
    private val notes = "plain words".encodeToByteArray()
    private val broken = png(unknownCritical)

    private val photoId = byteArrayOf(1)
    private val notesId = byteArrayOf(2)
    private val brokenId = byteArrayOf(3)
    private val unverifiedId = byteArrayOf(4)
    private val lockingId = byteArrayOf(5)
    private val moreNotesId = byteArrayOf(6)
    private val goneId = byteArrayOf(7)
    private val bigId = byteArrayOf(8)

    /** Ids of files a newer version of the app saved. */
    private val newerIds = 9..11

    /** Ids of four more copies of [photo]: files the check can clean. */
    private val photoCopyIds = 12..15

    /** Larger than the screen's thousand steps of progress, a byte at a time. */
    private val big = ByteArray(5_000) { 'x'.code.toByte() }

    private val bytes =
        mapOf(
            photoId.toList() to photo,
            notesId.toList() to notes,
            brokenId.toList() to broken,
            moreNotesId.toList() to "more words".encodeToByteArray(),
            bigId.toList() to big,
        ) + photoCopyIds.associate { listOf(it.toByte()) to photo }

    private fun candidate(
        id: ByteArray,
        name: String,
        mime: String = "image/png",
    ) = ExportCandidate(id.copyOf(), ExportItem(name, mime), bytes[id.toList()]?.size?.toLong() ?: 10L)

    private val photoCandidate = candidate(photoId, "photo.png")
    private val notesCandidate = candidate(notesId, "notes.txt", "text/plain")
    private val brokenCandidate = candidate(brokenId, "broken.png")
    private val unverifiedCandidate = candidate(unverifiedId, "changed.png")
    private val lockingCandidate = candidate(lockingId, "locked.png")
    private val moreNotesCandidate = candidate(moreNotesId, "more.txt", "text/plain")
    private val goneCandidate = candidate(goneId, "gone.png")
    private val bigCandidate = candidate(bigId, "big.txt", "text/plain")
    private val newer = newerIds.map { candidate(byteArrayOf(it.toByte()), "newer-$it.png") }
    private val photoCopies = photoCopyIds.map { candidate(byteArrayOf(it.toByte()), "copy-$it.png") }

    /** Every id a check opened, in order. */
    private val opened = mutableListOf<List<Byte>>()

    private fun openSource(
        id: ByteArray,
        wanted: () -> Boolean,
    ): Outcome<PlanSource> {
        opened += id.toList()
        return when {
            id.contentEquals(unverifiedId) -> Outcome.Err(VaultError.Crypto.IntegrityFailure)
            id.contentEquals(lockingId) -> Outcome.Err(VaultError.Stopped)
            id.contentEquals(goneId) -> Outcome.Err(VaultError.Io(NoSuchElementException("gone")))
            id.single().toInt() in newerIds -> Outcome.Err(VaultError.Crypto.UnsupportedFormatVersion)
            else -> Outcome.Ok(RangeReaderPlanSource(BytesRangeReader(bytes.getValue(id.toList())), wanted))
        }
    }

    private val reporter = NotSavedReporter { _, _, _ -> }
    private val lifecycle = LifecycleRegistry().apply { resume() }
    private val back = BackDispatcher()
    private val picker = FakeExportPicker()

    /** What the vault answers after writing an item whole, by id; `Ok` when absent. */
    private val readAnswers = mutableMapOf<List<Byte>, VaultError>()

    /** Runs as each item's read starts, so a test can press stop or lock partway. */
    private var onRead: (ByteArray) -> Unit = {}

    /** How many bytes the vault hands over at a time. */
    private var piece = Int.MAX_VALUE

    /** Every hold and release the export asked of the screen, in order. */
    private val awake = mutableListOf<Boolean>()

    /** The screen's scope: a test cancels it, with the lifecycle's end, to stand in for a lock. */
    private lateinit var screen: CoroutineScope

    private val vault =
        FakeVaultItems(
            onOpenWanted = { id, sink, stillWanted ->
                onRead(id)
                val whole = bytes.getValue(id.toList())
                try {
                    for (start in whole.indices step piece) {
                        val item = Buffer().apply { write(whole, start, minOf(start + piece, whole.size)) }
                        sink.write(item, item.size)
                    }
                    val failure = readAnswers[id.toList()] ?: if (!stillWanted()) VaultError.Stopped else null
                    if (failure == null) Outcome.Ok(Unit) else Outcome.Err(failure)
                } catch (e: IOException) {
                    Outcome.Err(VaultError.Io(e))
                }
            },
        )

    /**
     * An export on a screen whose work runs on this test's scheduler: the screen's on one dispatcher, the reads on
     * another, as in the app — so a read's progress reaches the screen the way it does there, not inline.
     */
    private fun TestScope.export(): DefaultVaultExport {
        val io = StandardTestDispatcher(testScheduler)
        val tools =
            ExportTools(
                plan = PlanExport(openSource = ::openSource, ioContext = io),
                write = WriteExport(vault, reporter, io),
                picker = picker,
            )
        screen = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        return DefaultVaultExport(tools, screen, back, lifecycle, keepAwake = { awake += it })
    }

    private fun DefaultVaultExport.asking(): ExportState.Asking = assertIs(state.value)

    // Checking.

    @Test
    fun starting_opens_the_dialog_checking_with_nothing_counted_yet() =
        runTest {
            val export = export()

            export.start(listOf(photoCandidate, notesCandidate, brokenCandidate), unreadable = 0)

            assertEquals(
                ExportState.Asking(
                    files = 3,
                    onlyName = null,
                    checking = true,
                    checked = 0,
                    found = emptySet(),
                    notCleaned = 0,
                    couldNotClean = 0,
                    unverified = 0,
                    unreadable = 0,
                    removeDetails = true,
                    exportUncleanable = false,
                    toExport = 0,
                ),
                export.state.value,
            )
        }

    @Test
    fun a_one_file_export_names_its_file() =
        runTest {
            val export = export()

            export.start(listOf(photoCandidate), unreadable = 0)

            assertEquals("photo.png", export.asking().onlyName)
        }

    @Test
    fun once_checked_the_dialog_says_what_was_found_and_counts_each_kind() =
        runTest {
            val export = export()

            // A different number of each kind, so no count can stand in for another.
            export.start(six + newer + photoCopies, unreadable = 1)
            advanceUntilIdle()

            val asking = export.asking()
            assertEquals(false, asking.checking)
            assertEquals(14, asking.files, "the files whose names would not open are selected too")
            assertEquals(13, asking.checked)
            assertEquals(5, asking.cleanable, "the photo and its four copies")
            assertEquals(setOf(ExportDetail.OwnerSerial, ExportDetail.DateTaken), asking.found)
            assertEquals(2, asking.notCleaned)
            assertEquals(1, asking.couldNotClean)
            assertEquals(1, asking.unverified)
            assertEquals(2, asking.unreadable, "one could not be read, one's name would not open")
            assertEquals(3, asking.needsUpdate, "saved by a newer version of the app")
            assertEquals(7, asking.toExport, "the five photos cleaned and the two notes as stored")
        }

    @Test
    fun a_second_start_while_the_dialog_is_open_changes_nothing() =
        runTest {
            val export = export()
            export.start(four, unreadable = 0)
            advanceUntilIdle()
            val open = export.state.value

            export.start(listOf(photoCandidate), unreadable = 0)

            assertEquals(open, export.state.value)
        }

    @Test
    fun checking_counts_each_file_as_it_is_checked() =
        runTest {
            val export = export()
            val checked = mutableListOf<Int>()
            export.state.subscribe { (it as? ExportState.Asking)?.let { asking -> checked += asking.checked } }

            export.start(listOf(photoCandidate, notesCandidate, brokenCandidate), unreadable = 0)
            advanceUntilIdle()

            assertEquals(listOf(0, 1, 2, 3), checked.distinct())
        }

    @Test
    fun cancelling_while_checking_closes_the_dialog_and_checks_no_more() =
        runTest {
            val export = export()

            export.start(listOf(photoCandidate, notesCandidate), unreadable = 0)
            export.cancel()
            advanceUntilIdle()

            assertEquals(ExportState.Closed, export.state.value)
            assertEquals(emptyList(), opened, "a file was checked after the cancel")
        }

    @Test
    fun a_lock_while_checking_closes_the_dialog() =
        runTest {
            val export = export()

            export.start(listOf(photoCandidate, lockingCandidate, notesCandidate), unreadable = 0)
            advanceUntilIdle()

            assertEquals(ExportState.Closed, export.state.value)
        }

    // Choices.

    private val four = listOf(photoCandidate, notesCandidate, brokenCandidate, unverifiedCandidate)

    /** [four], a second file left as stored, and one that cannot be read. */
    private val six = four + moreNotesCandidate + goneCandidate

    @Test
    fun with_cleaning_off_every_file_read_leaves_as_stored() =
        runTest {
            val export = export()
            export.start(four, unreadable = 0)
            advanceUntilIdle()

            export.setRemoveDetails(false)
            assertEquals(false, export.asking().removeDetails)
            assertEquals(3, export.asking().toExport, "the file that could not be cleaned leaves too")

            export.setRemoveDetails(true)
            assertEquals(2, export.asking().toExport)
        }

    @Test
    fun choosing_to_export_the_files_that_could_not_be_cleaned_counts_them_in() =
        runTest {
            val export = export()
            export.start(four, unreadable = 0)
            advanceUntilIdle()

            export.setExportUncleanable(true)

            assertEquals(true, export.asking().exportUncleanable)
            assertEquals(3, export.asking().toExport)
        }

    @Test
    fun a_choice_made_while_checking_holds_once_checking_ends() =
        runTest {
            val export = export()
            export.start(four, unreadable = 0)

            export.setRemoveDetails(false)
            advanceUntilIdle()

            assertEquals(false, export.asking().removeDetails)
            assertEquals(3, export.asking().toExport)
        }

    @Test
    fun choices_outside_the_dialog_change_nothing() =
        runTest {
            val export = export()

            export.setRemoveDetails(false)
            export.setExportUncleanable(true)

            assertEquals(ExportState.Closed, export.state.value)
        }

    @Test
    fun save_to_waits_for_checking_and_for_something_to_write() =
        runTest {
            val ready =
                ExportState.Asking(
                    files = 2,
                    onlyName = null,
                    checking = false,
                    checked = 2,
                    found = emptySet(),
                    notCleaned = 0,
                    couldNotClean = 0,
                    unverified = 0,
                    unreadable = 0,
                    removeDetails = true,
                    exportUncleanable = false,
                    toExport = 1,
                )
            assertEquals(true, ready.canSave())
            assertEquals(false, ready.copy(checking = true).canSave(), "still checking")
            assertEquals(false, ready.copy(toExport = 0).canSave(), "nothing to write")

            assertEquals(true, ready.showsFound())
            assertEquals(false, ready.copy(removeDetails = false).showsFound(), "nothing is removed")

            assertEquals(false, ready.offersChoice(), "no file could not be cleaned")
            assertEquals(true, ready.copy(couldNotClean = 1).offersChoice())
            val cleaningOff = ready.copy(couldNotClean = 1, removeDetails = false)
            assertEquals(false, cleaningOff.offersChoice(), "all leave as stored")
        }

    // Saving.

    @Test
    fun save_to_does_nothing_while_checking() =
        runTest {
            val export = export()
            export.start(four, unreadable = 0)

            export.saveTo()

            assertEquals(true, export.asking().checking)
            assertEquals(emptyList(), picker.asked)
        }

    @Test
    fun save_to_does_nothing_with_nothing_to_write() =
        runTest {
            val export = export()
            export.start(listOf(brokenCandidate), unreadable = 0)
            advanceUntilIdle()

            export.saveTo()
            advanceUntilIdle()

            assertIs<ExportState.Asking>(export.state.value)
            assertEquals(emptyList(), picker.asked)
        }

    @Test
    fun save_to_asks_the_picker_about_the_files_that_will_be_written() =
        runTest {
            val export = export()
            export.start(four, unreadable = 0)
            advanceUntilIdle()

            export.saveTo()
            assertEquals(ExportState.Picking, export.state.value)
            advanceUntilIdle()

            val asked = picker.asked.map { items -> items.map { it.name to it.mime } }
            assertEquals(listOf(listOf("photo.png" to "image/png", "notes.txt" to "text/plain")), asked)
        }

    @Test
    fun a_pick_cancelled_or_not_shown_returns_to_the_dialog_as_it_was() =
        runTest {
            // Android throws ActivityNotFoundException, a RuntimeException, where no app can show the picker.
            val failures = listOf(null, IllegalStateException("no window"), RuntimeException("no app shows it"))
            for (failure in failures) {
                picker.answer = null
                picker.failure = failure
                val export = export()
                export.start(four, unreadable = 0)
                advanceUntilIdle()
                export.setExportUncleanable(true)
                val before = export.state.value

                export.saveTo()
                advanceUntilIdle()

                assertEquals(before, export.state.value, "after $failure")
            }
        }

    @Test
    fun the_files_are_written_and_the_result_counts_each_kind() =
        runTest {
            val destination = FakeExportDestination()
            picker.answer = destination
            val export = export()
            export.start(four, unreadable = 1)
            advanceUntilIdle()

            export.saveTo()
            advanceUntilIdle()

            assertEquals(listOf("photo.png", "notes.txt"), destination.asked)
            assertTrue(destination.file("photo.png").bytes.size < photo.size, "the photo was not cleaned")
            assertContentEquals(notes, destination.file("notes.txt").bytes)
            assertEquals(
                ExportState.Done(
                    exported = 2,
                    skipped = 1,
                    unverified = 1,
                    outOfSpace = 0,
                    couldNotExport = 1,
                    notFinished = 0,
                ),
                export.state.value,
            )
        }

    @Test
    fun the_result_adds_failures_while_writing_to_those_found_before() =
        runTest {
            picker.answer =
                FakeExportDestination(
                    writeFailures = mapOf("notes.txt" to (1L to IOException("gone"))),
                    createFailures = mapOf("broken.png" to VaultError.Storage.Full),
                )
            readAnswers[photoId.toList()] = VaultError.Crypto.IntegrityFailure
            val export = export()
            export.start(six + newer, unreadable = 2)
            advanceUntilIdle()
            export.setExportUncleanable(true)

            export.saveTo()
            advanceUntilIdle()

            assertEquals(
                ExportState.Done(
                    exported = 1,
                    skipped = 0,
                    unverified = 2,
                    outOfSpace = 1,
                    // The write that failed, the file that could not be read, the two whose names would not open.
                    couldNotExport = 4,
                    notFinished = 0,
                    // Never read, never written, and never folded into the files that could not be exported.
                    needsUpdate = 3,
                ),
                export.state.value,
            )
        }

    @Test
    fun writing_says_which_file_and_how_far() =
        runTest {
            val export = export()
            val writing = mutableListOf<ExportState.Writing>()
            export.state.subscribe { (it as? ExportState.Writing)?.let(writing::add) }
            export.start(four, unreadable = 0)
            advanceUntilIdle()

            export.saveTo()
            advanceUntilIdle()

            assertEquals(listOf(1, 2), writing.map { it.file }.distinct())
            assertTrue(writing.all { it.files == 2 && it.total == (photo.size + notes.size).toLong() })
            assertEquals(writing.map { it.written }.sorted(), writing.map { it.written })
        }

    @Test
    fun dismissing_the_result_closes_it() =
        runTest {
            val export = export()
            export.start(listOf(notesCandidate), unreadable = 0)
            advanceUntilIdle()
            export.saveTo()
            advanceUntilIdle()
            assertIs<ExportState.Done>(export.state.value)

            export.dismiss()

            assertEquals(ExportState.Closed, export.state.value)
        }

    @Test
    fun the_screen_hears_of_progress_by_the_thousandth_not_by_the_write() =
        runTest {
            piece = 1
            val export = export()
            var shown = 0
            export.state.subscribe { if (it is ExportState.Writing) shown++ }
            export.start(listOf(bigCandidate, notesCandidate), unreadable = 0)
            advanceUntilIdle()

            export.saveTo()
            advanceUntilIdle()

            assertIs<ExportState.Done>(export.state.value)
            val writes = big.size + notes.size
            assertTrue(shown in 2..1_002, "$shown screen updates for $writes writes")
        }

    // Stopping, and back.

    /** Starts writing [four] with what each read does set first; the result once it has run. */
    private fun TestScope.writeFour(
        export: DefaultVaultExport,
        whileReadingPhoto: () -> Unit,
    ): ExportState {
        onRead = { id -> if (id.contentEquals(photoId)) whileReadingPhoto() }
        export.start(four, unreadable = 0)
        advanceUntilIdle()
        export.saveTo()
        advanceUntilIdle()
        return export.state.value
    }

    @Test
    fun stop_asks_first_and_carrying_on_finishes_the_export() =
        runTest {
            val export = export()
            val asked = mutableListOf<Boolean>()
            export.state.subscribe { (it as? ExportState.Writing)?.let { writing -> asked += writing.askingToStop } }

            val end =
                writeFour(export) {
                    export.requestStop()
                    export.keepExporting()
                }

            assertEquals(listOf(false, true, false), asked.distinctConsecutive())
            assertEquals(2, (end as ExportState.Done).exported)
        }

    @Test
    fun confirming_the_stop_leaves_the_file_being_written_unfinished_and_starts_no_other() =
        runTest {
            val destination = FakeExportDestination()
            picker.answer = destination
            val export = export()
            val shown = mutableListOf<ExportState.Writing>()
            export.state.subscribe { (it as? ExportState.Writing)?.let(shown::add) }

            val end =
                writeFour(export) {
                    export.requestStop()
                    export.confirmStop()
                    // Asked again while it lands: there is nothing left to ask.
                    export.requestStop()
                }

            assertTrue(shown.any { it.stopping }, "the stop was never shown landing")
            assertTrue(shown.none { it.stopping && it.askingToStop }, "a stop already landing was asked about")
            assertEquals(listOf("photo.png"), destination.asked)
            assertTrue(destination.file("photo.png").deleted)
            assertEquals(2, (end as ExportState.Done).notFinished)
        }

    @Test
    fun a_stop_answer_without_a_question_changes_nothing() =
        runTest {
            val export = export()
            val end =
                writeFour(export) {
                    export.confirmStop()
                    export.keepExporting()
                    // Neither does a cancel, nor a dismiss: those are the dialog's and the result's.
                    export.cancel()
                    export.dismiss()
                }

            assertEquals(2, (end as ExportState.Done).exported)
        }

    @Test
    fun stop_is_ignored_outside_the_writing() =
        runTest {
            val export = export()
            export.start(four, unreadable = 0)
            advanceUntilIdle()
            val before = export.state.value

            export.requestStop()
            export.confirmStop()
            export.dismiss()

            assertEquals(before, export.state.value)
        }

    @Test
    fun the_bar_fills_by_the_bytes_read_and_never_past_its_end() =
        runTest {
            assertEquals(0.25f, writtenFraction(ExportState.Writing(1, 2, written = 25, total = 100)))
            assertEquals(0f, writtenFraction(ExportState.Writing(1, 1, written = 0, total = 0)), "nothing to write")
            assertEquals(1f, writtenFraction(ExportState.Writing(1, 1, written = 120, total = 100)))
        }

    @Test
    fun back_is_the_exports_while_it_is_on_screen_and_no_one_elses_after() =
        runTest {
            val export = export()
            assertFalse(back.back(), "back was taken with no export on screen")

            export.start(four, unreadable = 0)
            advanceUntilIdle()
            assertTrue(back.back())
            assertEquals(ExportState.Closed, export.state.value, "back in the dialog cancels it")
            assertFalse(back.back())
        }

    @Test
    fun back_while_writing_asks_to_stop_and_back_again_carries_on() =
        runTest {
            val export = export()
            val asked = mutableListOf<Boolean>()
            export.state.subscribe { (it as? ExportState.Writing)?.let { writing -> asked += writing.askingToStop } }

            val end =
                writeFour(export) {
                    back.back()
                    back.back()
                }

            assertEquals(listOf(false, true, false), asked.distinctConsecutive())
            assertIs<ExportState.Done>(end)
            assertTrue(back.back(), "back closes the result")
            assertEquals(ExportState.Closed, export.state.value)
        }

    @Test
    fun the_back_callback_goes_with_the_screen() =
        runTest {
            val export = export()
            export.start(four, unreadable = 0)

            lifecycle.destroy()

            assertFalse(back.back())
        }

    // The screen kept on.

    @Test
    fun checking_and_picking_leave_the_screen_to_sleep() =
        runTest {
            picker.answer = null
            val export = export()
            export.start(four, unreadable = 0)
            advanceUntilIdle()

            export.saveTo()
            assertEquals(ExportState.Picking, export.state.value)
            advanceUntilIdle()

            assertIs<ExportState.Asking>(export.state.value, "the pick was not cancelled")
            assertEquals(emptyList(), awake)
        }

    @Test
    fun the_screen_is_kept_on_from_the_pick_until_the_result() =
        runTest {
            val export = export()
            var whileWriting: List<Boolean> = emptyList()

            val end = writeFour(export) { whileWriting = awake.toList() }

            assertEquals(listOf(true), whileWriting)
            assertIs<ExportState.Done>(end)
            assertEquals(listOf(true, false), awake)
            export.dismiss()
            assertEquals(listOf(true, false), awake, "closing the result held or let go again")
        }

    @Test
    fun a_stop_or_every_file_failing_lets_the_screen_sleep_at_the_result() =
        runTest {
            val stopped = export()
            val stopEnd =
                writeFour(stopped) {
                    stopped.requestStop()
                    stopped.confirmStop()
                }
            assertIs<ExportState.Done>(stopEnd)
            assertEquals(listOf(true, false), awake, "after a stop")

            awake.clear()
            readAnswers[photoId.toList()] = VaultError.Crypto.IntegrityFailure
            readAnswers[notesId.toList()] = VaultError.Io(IOException("gone"))
            val failed = export()
            val failEnd = writeFour(failed) {}
            assertEquals(0, (failEnd as ExportState.Done).exported)
            assertEquals(listOf(true, false), awake, "after every file failed")
        }

    @Test
    fun a_lock_while_writing_lets_the_screen_sleep() =
        runTest {
            val export = export()

            val end =
                writeFour(export) {
                    screen.cancel()
                    lifecycle.destroy()
                }

            assertIs<ExportState.Writing>(end, "the lock's end reached the screen")
            assertEquals(listOf(true, false), awake)
        }

    @Test
    fun once_the_screen_has_gone_nothing_holds_it_awake_again() =
        runTest {
            piece = 1
            val export = export()

            // The screen goes, its work carrying on: the progress still to come must not take the screen again.
            writeFour(export) { lifecycle.destroy() }

            assertEquals(listOf(true, false), awake)
        }

    @Test
    fun a_lock_in_the_dialog_leaves_the_screen_alone() =
        runTest {
            val export = export()
            export.start(four, unreadable = 0)
            advanceUntilIdle()

            screen.cancel()
            lifecycle.destroy()

            assertEquals(emptyList(), awake)
        }

    private fun <T> List<T>.distinctConsecutive(): List<T> =
        filterIndexed { i, value -> i == 0 || this[i - 1] != value }
}
