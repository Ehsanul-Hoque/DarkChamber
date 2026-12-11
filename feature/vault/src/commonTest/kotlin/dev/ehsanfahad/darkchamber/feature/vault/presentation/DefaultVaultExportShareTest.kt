package dev.ehsanfahad.darkchamber.feature.vault.presentation

import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import dev.ehsanfahad.darkchamber.core.model.NotSavedKind
import dev.ehsanfahad.darkchamber.core.model.NotSavedReason
import dev.ehsanfahad.darkchamber.core.model.NotSavedReporter
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.feature.vault.BytesRangeReader
import dev.ehsanfahad.darkchamber.feature.vault.FakeExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.FakePendingShare
import dev.ehsanfahad.darkchamber.feature.vault.FakeShareHandoff
import dev.ehsanfahad.darkchamber.feature.vault.FakeVaultItems
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareKeep
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareKind
import dev.ehsanfahad.darkchamber.feature.vault.data.RangeReaderPlanSource
import dev.ehsanfahad.darkchamber.feature.vault.domain.ExportCandidate
import dev.ehsanfahad.darkchamber.feature.vault.domain.PlanExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.PlanSource
import dev.ehsanfahad.darkchamber.feature.vault.domain.WriteExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.WriteShare
import dev.ehsanfahad.darkchamber.feature.vault.png
import dev.ehsanfahad.darkchamber.feature.vault.text
import dev.ehsanfahad.darkchamber.feature.vault.time
import dev.ehsanfahad.darkchamber.feature.vault.unknownCritical
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * [DefaultVaultExport]'s Share and Open in…: what the dialog offers, how long the copies are kept, and what a share
 * does from its write to the hand-off — the vault locking once an app is picked, the copies given up when none is.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultVaultExportShareTest {
    private val photo = png(text("Author", "Jane"), time)
    private val notes = "plain words".encodeToByteArray()
    private val broken = png(unknownCritical)

    private val photoId = byteArrayOf(1)
    private val notesId = byteArrayOf(2)
    private val brokenId = byteArrayOf(3)

    private val bytes = mapOf(photoId.toList() to photo, notesId.toList() to notes, brokenId.toList() to broken)

    private fun candidate(
        id: ByteArray,
        name: String,
        mime: String,
    ) = ExportCandidate(id.copyOf(), ExportItem(name, mime), bytes.getValue(id.toList()).size.toLong())

    private val photoCandidate = candidate(photoId, "photo.png", "image/png")
    private val notesCandidate = candidate(notesId, "notes.txt", "text/plain")
    private val brokenCandidate = candidate(brokenId, "broken.png", "image/png")

    private fun openSource(
        id: ByteArray,
        wanted: () -> Boolean,
    ): Outcome<PlanSource> = Outcome.Ok(RangeReaderPlanSource(BytesRangeReader(bytes.getValue(id.toList())), wanted))

    /** What the vault answers after writing an item whole, by id; `Ok` when absent. */
    private val readAnswers = mutableMapOf<List<Byte>, VaultError>()

    /** Runs as each item's read starts, so a test can lock partway. */
    private var onRead: (ByteArray) -> Unit = {}

    private val vault =
        FakeVaultItems(
            onOpenWanted = { id, sink, _ ->
                onRead(id)
                val whole = bytes.getValue(id.toList())
                sink.write(Buffer().apply { write(whole) }, whole.size.toLong())
                readAnswers[id.toList()]?.let { Outcome.Err(it) } ?: Outcome.Ok(Unit)
            },
        )

    private val reports = mutableListOf<Triple<NotSavedKind, NotSavedReason, Int>>()
    private val reporter = NotSavedReporter { kind, reason, count -> reports += Triple(kind, reason, count) }
    private var handoff = FakeShareHandoff()
    private var locks = 0

    /** The screen's scope: a test cancels it to stand in for a lock. */
    private lateinit var screen: CoroutineScope

    /** An export on a screen, as in the app; with [sharing] off, as where nothing can be handed to another app. */
    private fun TestScope.export(sharing: Boolean = true): DefaultVaultExport {
        val io = StandardTestDispatcher(testScheduler)
        val shareTools = ShareTools(handoff, WriteShare(vault, reporter, io), lockVault = { locks++ })
        val tools =
            ExportTools(
                plan = PlanExport(openSource = ::openSource, ioContext = io),
                write = WriteExport(vault, reporter, io),
                picker = FakeExportPicker(),
                sharing = shareTools.takeIf { sharing },
            )
        screen = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val lifecycle = LifecycleRegistry().apply { resume() }
        return DefaultVaultExport(tools, screen, BackDispatcher(), lifecycle)
    }

    private fun DefaultVaultExport.asking(): ExportState.Asking = assertIs(state.value)

    /** The dialog for [candidates], checked. */
    private fun TestScope.checked(
        candidates: List<ExportCandidate>,
        unreadable: Int = 0,
        sharing: Boolean = true,
    ): DefaultVaultExport =
        export(sharing).also {
            it.start(candidates, unreadable)
            advanceUntilIdle()
        }

    // Offering.

    /** Where nothing can be handed to another app, the dialog is Save to…'s alone. */
    @Test
    fun without_a_hand_off_neither_share_nor_open_in_is_offered() =
        runTest {
            val asking = checked(listOf(photoCandidate), sharing = false).asking()

            assertFalse(asking.handsOff)
            assertFalse(asking.offersShare())
            assertFalse(asking.offersOpenIn())
            assertFalse(asking.showsKeepChoice())
        }

    /** Share takes one file or many; Open in… opens one file in one app, so it is offered for exactly one. */
    @Test
    fun share_is_offered_for_any_count_and_open_in_for_exactly_one_file() =
        runTest {
            val one = checked(listOf(photoCandidate)).asking()
            val two = checked(listOf(photoCandidate, notesCandidate)).asking()
            val oneAndAnUnreadable = checked(listOf(photoCandidate), unreadable = 1).asking()

            assertTrue(one.offersShare() && two.offersShare() && oneAndAnUnreadable.offersShare())
            assertTrue(one.offersOpenIn(), "one file")
            assertFalse(two.offersOpenIn(), "two files")
            assertFalse(oneAndAnUnreadable.offersOpenIn(), "two selected, one whose name would not open")
        }

    /** The time choice shows where the platform keeps the copies for it (Android), not where it does not (iOS). */
    @Test
    fun the_keep_choice_shows_where_the_platform_offers_it() =
        runTest {
            val choosing = checked(listOf(photoCandidate)).asking()

            assertTrue(choosing.copy(keepChoice = true).showsKeepChoice())
            assertFalse(choosing.copy(keepChoice = false).showsKeepChoice())
            assertFalse(choosing.copy(keepChoice = true, handsOff = false).showsKeepChoice())
            assertTrue(checked(listOf(photoCandidate)).asking().keepChoice, "the platform's answer reaches the dialog")
            handoff = FakeShareHandoff(offersKeepChoice = false)
            assertFalse(checked(listOf(photoCandidate)).asking().keepChoice, "and so does its no")
        }

    /**
     * Copies an earlier share keeps when the dialog opens reach it; the line about them shows only where this share's
     * time is chosen too.
     */
    @Test
    fun earlier_copies_kept_show_where_the_time_is_chosen() =
        runTest {
            handoff = FakeShareHandoff(earlierCopiesKept = true)
            val keptBefore = checked(listOf(photoCandidate)).asking()
            assertTrue(keptBefore.earlierKept, "the hand-off's answer reaches the dialog")
            assertTrue(keptBefore.showsEarlierKept())
            assertFalse(keptBefore.copy(keepChoice = false).showsEarlierKept(), "no time chosen (iOS)")
            assertFalse(keptBefore.copy(handsOff = false).showsEarlierKept(), "no hand-off")

            handoff = FakeShareHandoff(earlierCopiesKept = false)
            val noneBefore = checked(listOf(photoCandidate)).asking()
            assertFalse(noneBefore.earlierKept, "and so does its no")
            assertFalse(noneBefore.showsEarlierKept())
        }

    /**
     * The dialog's actions, top to bottom. Save to… alone keeps its row: Cancel, then Save to…. With a hand-off there
     * are three or four, too many for a row, so they stack — the first action on top (Open in… when the dialog opened
     * for it, else Save to…), Cancel last.
     */
    @Test
    fun the_actions_and_their_order() =
        runTest {
            val saveOnly = checked(listOf(photoCandidate), sharing = false).asking()
            val one = checked(listOf(photoCandidate)).asking()
            val two = checked(listOf(photoCandidate, notesCandidate)).asking()

            assertEquals(listOf(ExportAction.Cancel, ExportAction.SaveTo), saveOnly.actions())
            assertFalse(saveOnly.stacksActions())
            assertEquals(
                listOf(ExportAction.SaveTo, ExportAction.Share, ExportAction.OpenIn, ExportAction.Cancel),
                one.actions(),
            )
            assertTrue(one.stacksActions())
            assertEquals(listOf(ExportAction.SaveTo, ExportAction.Share, ExportAction.Cancel), two.actions())
            assertEquals(
                listOf(ExportAction.OpenIn, ExportAction.Share, ExportAction.SaveTo, ExportAction.Cancel),
                one.copy(openInFirst = true).actions(),
            )
        }

    /** The choices and the starting one were set from measuring real receiving apps: pinned, not drifting. */
    @Test
    fun the_keep_choices_are_2_5_15_and_30_minutes_starting_at_5() {
        assertEquals(listOf(2.minutes, 5.minutes, 15.minutes, 30.minutes), ShareKeep.choices)
        assertEquals(5.minutes, ShareKeep.default)
        assertEquals(30.minutes, ShareKeep.longest)
    }

    @Test
    fun the_keep_starts_at_the_default_and_takes_only_a_choice_offered() =
        runTest {
            val export = checked(listOf(photoCandidate))
            assertEquals(5.minutes, export.asking().keep)

            export.setKeep(15.minutes)
            assertEquals(15.minutes, export.asking().keep)

            export.setKeep(7.minutes)
            assertEquals(15.minutes, export.asking().keep, "7 minutes is not a choice")
        }

    /** Opened from a page the viewer cannot show, the dialog puts Open in… first; from anywhere else, it does not. */
    @Test
    fun the_dialog_can_open_with_open_in_first() =
        runTest {
            val export = export()

            export.start(listOf(photoCandidate), 0, openInFirst = true)
            assertTrue(export.asking().openInFirst)

            val plain = export()
            plain.start(listOf(photoCandidate), 0)
            assertFalse(plain.asking().openInFirst)
        }

    // Writing and handing off.

    /** Before any copy is written, the planned files must fit with room to spare; if not, nothing is written. */
    @Test
    fun copies_that_would_not_fit_are_never_written() =
        runTest {
            handoff.room = false
            val export = checked(listOf(photoCandidate, notesCandidate))

            export.share()
            advanceUntilIdle()

            assertEquals(listOf(listOf(photo.size.toLong(), notes.size.toLong())), handoff.roomAsked)
            assertTrue(handoff.made.isEmpty(), "a share was begun")
            assertTrue(export.asking().noRoom)

            export.setRemoveDetails(false)
            assertFalse(export.asking().noRoom, "a new choice is a new question")
        }

    /**
     * Share writes every copy, opens the share sheet with the keep chosen, and — once an app is picked — locks the
     * vault, so it is not left open beside the app that now has the files. The copies are not given up: the receiving
     * app reads them after the lock.
     */
    @Test
    fun a_pick_after_sharing_locks_the_vault_and_keeps_the_copies() =
        runTest {
            val export = checked(listOf(photoCandidate, notesCandidate))
            val sheet = CompletableDeferred<Handoff>()
            handoff.newPending = { FakePendingShare(sheet = sheet) }
            export.setKeep(15.minutes)

            export.share()
            advanceUntilIdle()
            val share = handoff.made.single()
            assertEquals(ExportState.Handing, export.state.value, "the sheet is up")
            assertEquals(listOf("photo.png", "notes.txt"), share.destination.asked)
            assertEquals(listOf(15.minutes), share.keeps)
            assertEquals(0, locks, "nothing picked yet")

            sheet.complete(Handoff.Picked)
            advanceUntilIdle()

            assertEquals(1, locks)
            assertEquals(0, share.discards)
            assertEquals(0, share.opens)
        }

    /** While a share's copies are written, the writing says which hand-off it is, so its lines can say so too. */
    @Test
    fun the_writing_knows_it_is_a_share_or_an_open_in() =
        runTest {
            for (kind in ShareKind.entries) {
                val export = checked(listOf(notesCandidate))
                var seen: ExportState? = null
                onRead = { seen = export.state.value }

                if (kind == ShareKind.OpenIn) export.openIn() else export.share()
                advanceUntilIdle()

                assertEquals(kind, assertIs<ExportState.Writing>(seen).handOff, "$kind")
            }
        }

    /**
     * One tap, one share: the dialog leaves the moment a share begins, so a second Share (or Open in…) before the
     * share's work has run begins nothing — as Save to… leaves for its picker at once.
     */
    @Test
    fun a_second_tap_before_the_share_runs_begins_nothing() =
        runTest {
            val export = checked(listOf(notesCandidate))

            export.share()
            val right = export.state.value
            export.share()
            export.openIn()

            assertEquals(1, handoff.made.size, "shares begun")
            val writing = assertIs<ExportState.Writing>(right, "the dialog left at once")
            assertEquals(ShareKind.Share, writing.handOff)
            advanceUntilIdle()
        }

    /** Open in… offers its one file to the apps that open it, not the share sheet, and a pick locks the vault too. */
    @Test
    fun open_in_hands_its_one_file_to_an_app_that_opens_it() =
        runTest {
            val export = checked(listOf(notesCandidate))

            export.openIn()
            advanceUntilIdle()

            val share = handoff.made.single()
            assertEquals(1, share.opens)
            assertEquals(0, share.shares)
            assertEquals(listOf(ShareKeep.default), share.keeps)
            assertEquals(1, locks)
        }

    @Test
    fun open_in_is_refused_for_more_than_one_file() =
        runTest {
            val export = checked(listOf(photoCandidate, notesCandidate))

            export.openIn()
            advanceUntilIdle()

            assertTrue(handoff.made.isEmpty())
            assertIs<ExportState.Asking>(export.state.value)
        }

    /** Nothing picked: the copies are given up at once, the vault stays open, and the result says so. */
    @Test
    fun no_pick_gives_the_copies_up_and_leaves_the_vault_open() =
        runTest {
            handoff.newPending = { FakePendingShare(answer = Handoff.NotPicked) }
            val export = checked(listOf(photoCandidate))

            export.share()
            advanceUntilIdle()

            assertEquals(1, handoff.made.single().discards)
            assertEquals(0, locks)
            val done = assertIs<ExportState.Done>(export.state.value)
            assertEquals(ShareKind.Share, done.handOff)
            assertTrue(done.nothingPicked)
            assertEquals(0, done.exported, "the copies were given up")
        }

    /** A copy that could not be written gives the whole share up before any app is offered it; the result says why. */
    @Test
    fun a_copy_not_written_ends_the_share_before_the_sheet() =
        runTest {
            readAnswers[notesId.toList()] = VaultError.Crypto.IntegrityFailure
            val export = checked(listOf(photoCandidate, notesCandidate))

            export.share()
            advanceUntilIdle()

            val share = handoff.made.single()
            assertEquals(0, share.shares + share.opens, "an app was offered half a share")
            assertEquals(1, share.discards)
            assertEquals(0, locks)
            val done = assertIs<ExportState.Done>(export.state.value)
            assertEquals(ShareKind.Share, done.handOff)
            assertFalse(done.nothingPicked)
            assertEquals(1, done.unverified)
            assertEquals(0, done.exported)
        }

    /** A stop while the copies are written gives the share up too, and nothing is offered. */
    @Test
    fun a_stop_while_writing_gives_the_share_up() =
        runTest {
            val export = checked(listOf(photoCandidate, notesCandidate))
            onRead = { id ->
                if (id.contentEquals(photoId)) {
                    export.requestStop()
                    export.confirmStop()
                    readAnswers[photoId.toList()] = VaultError.Stopped
                }
            }

            export.share()
            advanceUntilIdle()

            val share = handoff.made.single()
            assertEquals(0, share.shares)
            assertEquals(1, share.discards)
            val done = assertIs<ExportState.Done>(export.state.value)
            assertEquals(ShareKind.Share, done.handOff)
            assertEquals(2, done.notFinished)
        }

    /**
     * The screen going while the sheet is up — a lock: the share is given up, and the sheet's answer arriving after
     * that hands nothing over and locks nothing (the lock already happened, or was never the share's to make).
     */
    @Test
    fun the_screen_going_with_the_sheet_up_gives_the_share_up_and_ignores_a_late_pick() =
        runTest {
            val sheet = CompletableDeferred<Handoff>()
            handoff.newPending = { FakePendingShare(sheet = sheet) }
            val export = checked(listOf(photoCandidate))
            export.share()
            advanceUntilIdle()
            val share = handoff.made.single()

            screen.cancel()
            advanceUntilIdle()
            sheet.complete(Handoff.Picked)
            advanceUntilIdle()

            assertEquals(1, share.discards)
            assertEquals(0, locks)
        }

    /** Nothing to share before the check ends, and nothing where sharing is not offered. */
    @Test
    fun share_waits_for_the_check_and_needs_a_hand_off() =
        runTest {
            val checking = export()
            checking.start(listOf(photoCandidate), 0)
            checking.share()

            val noHandOff = checked(listOf(photoCandidate), sharing = false)
            noHandOff.share()
            noHandOff.openIn()
            advanceUntilIdle()

            assertTrue(handoff.made.isEmpty())
            assertIs<ExportState.Asking>(noHandOff.state.value)
        }

    /** Files that could not be cleaned are skipped by default, as for Save to…: the share leaves without them. */
    @Test
    fun a_share_leaves_without_the_files_skipped() =
        runTest {
            val export = checked(listOf(photoCandidate, brokenCandidate))

            export.share()
            advanceUntilIdle()

            val share = handoff.made.single()
            assertEquals(listOf("photo.png"), share.destination.asked)
            assertEquals(1, locks)
        }
}
