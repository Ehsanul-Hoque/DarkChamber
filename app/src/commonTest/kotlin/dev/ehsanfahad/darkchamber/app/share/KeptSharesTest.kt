package dev.ehsanfahad.darkchamber.app.share

import dev.ehsanfahad.darkchamber.app.export.ShareCopy
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.storage.SharedCopy
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff
import dev.ehsanfahad.darkchamber.feature.vault.api.PendingShare
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareHandoff
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * The app's hand-off over the keeper: a share's copies are offered through the platform's sheet, handed over at the
 * pick and kept to their deadline, or given up — nothing picked, a pick after a lock, a share that ended short.
 */
class KeptSharesTest {
    private val testDir = Path(SystemTemporaryDirectory, "kst-${Random.nextULong()}")
    private val area = VaultStorage(testDir).sharedCopies

    @AfterTest
    fun cleanup() = deleteRecursively(testDir)

    /** A sheet the test answers: records what it was offered, picks (calling `onPicked`) or not. */
    private class TestSheet(
        override val offersKeepChoice: Boolean = true,
        private val answer: (onPicked: () -> Boolean) -> Handoff = { onPicked ->
            onPicked()
            Handoff.Picked
        },
    ) : ShareSheet {
        val offers = mutableListOf<Pair<List<ShareCopy>, Boolean>>()

        override suspend fun offer(
            copies: List<ShareCopy>,
            openIn: Boolean,
            onPicked: () -> Boolean,
        ): Handoff {
            offers += copies to openIn
            return answer(onPicked)
        }
    }

    private fun TestScope.keeper(): SharedCopiesKeeper =
        SharedCopiesKeeper(
            area = area,
            now = { BASE + testScheduler.currentTime },
            mainContext = StandardTestDispatcher(testScheduler),
        )

    private fun ShareHandoff.shareOf(vararg names: String): PendingShare {
        val share = newShare()
        names.forEach { name ->
            val file = assertIs<Outcome.Ok<ExportFile>>(share.create(ExportItem(name, "image/jpeg"))).value
            file.sink.buffered().use { it.writeString("cleaned bytes") }
        }
        return share
    }

    private fun copiesLeft(): Int = assertIs<Outcome.Ok<List<SharedCopy>>>(area.list()).value.size

    // Offering.

    /** No area, no sharing: the dialog then offers neither Share nor Open in…. */
    @Test
    fun without_an_area_nothing_is_offered() =
        runTest {
            val keeper = SharedCopiesKeeper(null, { BASE }, StandardTestDispatcher(testScheduler))

            assertNull(keeper.handoff(TestSheet()))
        }

    /** Whether the time is chosen is the platform's to say. */
    @Test
    fun the_keep_choice_is_the_sheets() =
        runTest {
            assertEquals(true, keeper().handoff(TestSheet(offersKeepChoice = true))?.offersKeepChoice)
            assertEquals(false, keeper().handoff(TestSheet(offersKeepChoice = false))?.offersKeepChoice)
        }

    /** The room check is the area's: a small share fits, one past any volume does not. */
    @Test
    fun room_is_asked_of_the_area() =
        runTest {
            val handoff = assertNotNull(keeper().handoff(TestSheet()))

            assertTrue(handoff.hasRoomFor(listOf(1L)))
            assertFalse(handoff.hasRoomFor(listOf(Long.MAX_VALUE / 2)))
        }

    /** Whether an earlier share's copies are kept is the keeper's countdown: none, then a pick's, then none again. */
    @Test
    fun earlier_copies_are_kept_while_the_countdown_runs() =
        runTest {
            val keeper = keeper()
            val handoff = assertNotNull(keeper.handoff(TestSheet()))
            assertFalse(handoff.earlierCopiesKept, "nothing shared yet")

            handoff.shareOf("a.jpg").share(5.minutes)
            assertTrue(handoff.earlierCopiesKept, "a pick's copies are kept")

            keeper.deleteNow()
            assertFalse(handoff.earlierCopiesKept, "deleted")
        }

    // Handing over.

    /** Picked: every copy was offered, in order, and is kept to the deadline the time chosen sets. */
    @Test
    fun a_pick_keeps_the_copies_for_the_time_chosen() =
        runTest {
            val keeper = keeper()
            val sheet = TestSheet()
            val share = assertNotNull(keeper.handoff(sheet)).shareOf("a.jpg", "b.jpg")

            assertEquals(Handoff.Picked, share.share(15.minutes))

            val (offered, openIn) = sheet.offers.single()
            assertEquals(listOf("a.jpg", "b.jpg"), offered.map { it.copy.path.name })
            assertFalse(openIn)
            assertEquals(SharedCopiesState.Kept(BASE + 15.minutes.inWholeMilliseconds), keeper.state.value)
            keeper.lock()
            assertEquals(2, copiesLeft(), "a lock after the pick leaves the receiver's copies")
        }

    /** Open in… offers its one copy as such. */
    @Test
    fun open_in_offers_its_one_copy() =
        runTest {
            val sheet = TestSheet()
            val share = assertNotNull(keeper().handoff(sheet)).shareOf("report.docx")

            assertEquals(Handoff.Picked, share.openIn(5.minutes))

            val (offered, openIn) = sheet.offers.single()
            assertEquals(listOf("report.docx"), offered.map { it.copy.path.name })
            assertTrue(openIn)
        }

    /** Open in… is for one file: more, and nothing is offered. */
    @Test
    fun open_in_with_more_than_one_copy_offers_nothing() =
        runTest {
            val sheet = TestSheet()
            val share = assertNotNull(keeper().handoff(sheet)).shareOf("a.jpg", "b.jpg")

            assertEquals(Handoff.NotPicked, share.openIn(5.minutes))
            assertTrue(sheet.offers.isEmpty())
        }

    /** A share with no copies has nothing to offer. */
    @Test
    fun a_share_with_no_copies_offers_nothing() =
        runTest {
            val sheet = TestSheet()
            val share = assertNotNull(keeper().handoff(sheet)).shareOf()

            assertEquals(Handoff.NotPicked, share.share(5.minutes))
            assertTrue(sheet.offers.isEmpty())
        }

    // Giving up.

    /** Nothing picked: no deadline is set, and the export's discard deletes the copies at once. */
    @Test
    fun nothing_picked_leaves_the_copies_to_the_discard() =
        runTest {
            val keeper = keeper()
            val share = assertNotNull(keeper.handoff(TestSheet { Handoff.NotPicked })).shareOf("a.jpg")

            assertEquals(Handoff.NotPicked, share.share(5.minutes))
            assertEquals(SharedCopiesState.None, keeper.state.value)
            assertEquals(1, copiesLeft(), "kept until the discard")

            share.discard()
            assertEquals(0, copiesLeft())
        }

    /** A pick after the vault locked hands nothing over: the lock already gave the share up. */
    @Test
    fun a_pick_after_a_lock_hands_nothing_over() =
        runTest {
            lateinit var keeper: SharedCopiesKeeper
            val sheet =
                TestSheet { onPicked ->
                    keeper.lock()
                    onPicked()
                    Handoff.Picked
                }
            keeper = keeper()
            val share = assertNotNull(keeper.handoff(sheet)).shareOf("a.jpg")

            assertEquals(Handoff.NotPicked, share.share(5.minutes))
            assertEquals(0, copiesLeft())
            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    /** A sheet that says "picked" without the pick being taken hands nothing over. */
    @Test
    fun a_pick_never_taken_is_not_picked() =
        runTest {
            val keeper = keeper()
            val share = assertNotNull(keeper.handoff(TestSheet { Handoff.Picked })).shareOf("a.jpg")

            assertEquals(Handoff.NotPicked, share.share(5.minutes))
            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    // Where the sheet's closing ends the share (no keep choice: iOS).

    /**
     * Picked through a sheet that keeps nothing after it closes: the vault still locks (picked), and the copies are
     * gone at once — with them the deadline, and nothing left to count down.
     */
    @Test
    fun a_pick_through_a_sheet_that_keeps_nothing_deletes_the_copies_at_once() =
        runTest {
            val keeper = keeper()
            val share = assertNotNull(keeper.handoff(TestSheet(offersKeepChoice = false))).shareOf("a.jpg", "b.jpg")

            assertEquals(Handoff.Picked, share.share(5.minutes))

            assertEquals(0, copiesLeft())
            assertNull(area.deadline())
            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    /**
     * A lock can land between the sheet's answer and the share's wait resuming (an app the sheet opens takes us to the
     * background): the copies still go as the sheet answers, not only once the wait resumes.
     */
    @Test
    fun a_pick_through_a_sheet_that_keeps_nothing_deletes_the_copies_even_if_the_wait_ends_first() =
        runTest {
            val keeper = keeper()
            val sheet =
                TestSheet(offersKeepChoice = false) { onPicked ->
                    onPicked()
                    throw CancellationException("the vault locked before the wait resumed")
                }
            val share = assertNotNull(keeper.handoff(sheet)).shareOf("a.jpg")

            assertFailsWith<CancellationException> { share.share(5.minutes) }

            assertEquals(0, copiesLeft())
            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    /** That share's copies only: an earlier share's, still inside their deadline, stay and stay counted down. */
    @Test
    fun a_sheet_that_keeps_nothing_leaves_an_earlier_shares_copies() =
        runTest {
            val keeper = keeper()
            val earlier = assertNotNull(keeper.handoff(TestSheet())).shareOf("kept.jpg")
            earlier.share(15.minutes)
            val share = assertNotNull(keeper.handoff(TestSheet(offersKeepChoice = false))).shareOf("a.jpg")

            assertEquals(Handoff.Picked, share.share(5.minutes))

            val left = assertIs<Outcome.Ok<List<SharedCopy>>>(area.list()).value
            assertEquals(listOf("kept.jpg"), left.map { it.path.name })
            assertEquals(SharedCopiesState.Kept(BASE + 15.minutes.inWholeMilliseconds), keeper.state.value)
        }

    /**
     * An area that cannot be read when the share ends says nothing about what is left there: the countdown keeps the
     * deadline the pick set — its deletion, and the start-up check, try again — rather than claiming the copies gone.
     */
    @Test
    fun an_area_unreadable_as_the_share_ends_keeps_its_deadline() =
        runTest {
            val keeper = keeper()
            val sheet =
                TestSheet(offersKeepChoice = false) { onPicked ->
                    // Unreadable by the time the sheet answers — and the share ends in that answer.
                    val shared = Path(testDir, "shared")
                    deleteRecursively(shared)
                    SystemFileSystem.sink(shared).close()
                    onPicked()
                    Handoff.Picked
                }
            val share = assertNotNull(keeper.handoff(sheet)).shareOf("a.jpg")

            assertEquals(Handoff.Picked, share.share(5.minutes))

            assertEquals(SharedCopiesState.Kept(BASE + 5.minutes.inWholeMilliseconds), keeper.state.value)
        }

    /** A sheet that keeps copies afterwards releases nothing at its close: the copies wait for their deadline. */
    @Test
    fun a_sheet_with_a_keep_choice_keeps_the_copies_past_its_close() =
        runTest {
            val share = assertNotNull(keeper().handoff(TestSheet(offersKeepChoice = true))).shareOf("a.jpg")

            share.share(5.minutes)

            assertEquals(1, copiesLeft())
            assertNotNull(area.deadline())
        }

    /** Once handed over, the export's discard leaves the copies: the receiver may still be reading. */
    @Test
    fun a_discard_after_the_pick_keeps_the_copies() =
        runTest {
            val share = assertNotNull(keeper().handoff(TestSheet())).shareOf("a.jpg")
            share.share(5.minutes)

            share.discard()

            assertEquals(1, copiesLeft())
        }

    // An earlier share's deadline, and a share still waiting.

    /**
     * An earlier share's deadline passes while the next share is written or offered: the earlier copies go, the
     * waiting share's stay — no app has been picked for them yet, and deleting them would hand that app nothing.
     */
    @Test
    fun an_earlier_deadline_spares_a_share_still_waiting() =
        runTest {
            val keeper = keeper()
            val handoff = assertNotNull(keeper.handoff(TestSheet()))
            handoff.shareOf("first.jpg").share(2.minutes)
            testScheduler.advanceTimeBy(1.minutes.inWholeMilliseconds)
            handoff.shareOf("second.jpg")

            testScheduler.advanceTimeBy(2.minutes.inWholeMilliseconds)
            testScheduler.runCurrent()

            val left = assertIs<Outcome.Ok<List<SharedCopy>>>(area.list()).value
            assertEquals(listOf("second.jpg"), left.map { it.path.name })
            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    /** The waiting share, picked after the earlier deadline, is kept to its own. */
    @Test
    fun a_share_picked_after_an_earlier_deadline_keeps_its_copies_to_its_own() =
        runTest {
            val keeper = keeper()
            val handoff = assertNotNull(keeper.handoff(TestSheet()))
            handoff.shareOf("first.jpg").share(2.minutes)
            val waiting = handoff.shareOf("second.jpg")
            testScheduler.advanceTimeBy(3.minutes.inWholeMilliseconds)
            testScheduler.runCurrent()

            assertEquals(Handoff.Picked, waiting.share(5.minutes))

            assertEquals(1, copiesLeft())
            val deadline = BASE + 8.minutes.inWholeMilliseconds
            assertEquals(SharedCopiesState.Kept(deadline), keeper.state.value)
        }

    /** Once picked, a share is spared no longer: its own deadline deletes it like any other. */
    @Test
    fun a_share_once_picked_goes_at_its_deadline() =
        runTest {
            val keeper = keeper()
            val handoff = assertNotNull(keeper.handoff(TestSheet()))
            handoff.shareOf("first.jpg").share(2.minutes)

            testScheduler.advanceTimeBy(3.minutes.inWholeMilliseconds)
            testScheduler.runCurrent()

            assertEquals(0, copiesLeft())
            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    /**
     * A keeper started afresh — a cold start, or the alarm waking a process Android ended — has no share waiting, so
     * the start-up rule deletes every copy past its deadline, a share's left unpicked by the ended process included.
     */
    @Test
    fun a_keeper_started_afresh_spares_nothing() =
        runTest {
            val ended = keeper()
            val handoff = assertNotNull(ended.handoff(TestSheet()))
            handoff.shareOf("first.jpg").share(2.minutes)
            handoff.shareOf("second.jpg")
            ended.close()
            testScheduler.advanceTimeBy(3.minutes.inWholeMilliseconds)

            keeper().refresh()

            assertEquals(0, copiesLeft())
        }

    private fun deleteRecursively(path: Path) {
        val md = SystemFileSystem.metadataOrNull(path) ?: return
        if (md.isDirectory) for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        SystemFileSystem.delete(path, mustExist = false)
    }

    private companion object {
        const val BASE = 1_796_750_000_000L
    }
}
