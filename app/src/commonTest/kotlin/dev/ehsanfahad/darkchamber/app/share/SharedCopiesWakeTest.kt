package dev.ehsanfahad.darkchamber.app.share

import dev.ehsanfahad.darkchamber.app.export.ShareDestination
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.storage.SharedCopy
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.minutes

/**
 * The keeper sets the platform's wake-up whenever its countdown changes: for the deadline while copies are kept, and
 * none once they are gone — so a killed app still has its copies deleted, and an empty area wakes nothing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedCopiesWakeTest {
    private val testDir = Path(SystemTemporaryDirectory, "swt-${Random.nextULong()}")
    private val area = VaultStorage(testDir).sharedCopies

    @AfterTest
    fun cleanup() = deleteRecursively(testDir)

    /** Records every call, in order: a deadline set, or `null` for a cancel. */
    private class RecordingWake : DeletionWake {
        val calls = mutableListOf<Long?>()

        override fun set(deadline: Long) {
            calls += deadline
        }

        override fun cancel() {
            calls += null
        }
    }

    private val wake = RecordingWake()

    private fun TestScope.keeper(): SharedCopiesKeeper =
        SharedCopiesKeeper(
            area = area,
            now = { BASE + testScheduler.currentTime },
            mainContext = StandardTestDispatcher(testScheduler),
            wake = wake,
        )

    private fun SharedCopiesKeeper.shareOfOne(): ShareDestination {
        val share = assertNotNull(newShare())
        val file = assertIs<Outcome.Ok<ExportFile>>(share.create(ExportItem("photo.jpg", "image/jpeg"))).value
        file.sink.buffered().use { it.writeString("cleaned bytes") }
        return share
    }

    private fun aCopy() {
        val copy = assertIs<Outcome.Ok<SharedCopy>>(area.beginShare().create("photo.jpg")).value
        copy.sink().buffered().use { it.writeString("cleaned bytes") }
    }

    private fun minutesFromBase(minutes: Int) = BASE + minutes.minutes.inWholeMilliseconds

    @Test
    fun a_pick_sets_the_wake_for_its_deadline() =
        runTest {
            val keeper = keeper()

            keeper.handedOver(keeper.shareOfOne(), 5.minutes)

            assertEquals(listOf<Long?>(minutesFromBase(5)), wake.calls)
        }

    @Test
    fun a_later_share_moves_the_wake_out() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 2.minutes)

            keeper.handedOver(keeper.shareOfOne(), 15.minutes)

            assertEquals(listOf<Long?>(minutesFromBase(2), minutesFromBase(15)), wake.calls)
        }

    /** The start-up check sets the wake again for copies still inside their deadline — a reboot dropped it. */
    @Test
    fun copies_found_inside_their_deadline_set_the_wake_again() =
        runTest {
            aCopy()
            area.setDeadline(minutesFromBase(4))

            keeper().refresh()

            assertEquals(listOf<Long?>(minutesFromBase(4)), wake.calls)
        }

    /** A wake that finds the copies past their deadline deletes them and sets no further wake. */
    @Test
    fun copies_found_past_their_deadline_cancel_the_wake() =
        runTest {
            aCopy()
            area.setDeadline(BASE - 1)

            keeper().refresh()

            assertEquals(listOf<Long?>(null), wake.calls)
        }

    @Test
    fun delete_now_cancels_the_wake() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 30.minutes)

            keeper.deleteNow()

            assertEquals(listOf(minutesFromBase(30), null), wake.calls)
        }

    /** Deleted at the deadline while the app runs: no wake left for copies that are gone. */
    @Test
    fun the_deletion_at_the_deadline_cancels_the_wake() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 2.minutes)

            advanceTimeBy(2.minutes.inWholeMilliseconds)
            runCurrent()

            assertEquals(listOf(minutesFromBase(2), null), wake.calls)
        }

    /** A Delete now that could not delete leaves the wake set: at its time the copies are tried again. */
    @Test
    fun a_delete_now_that_fails_leaves_the_wake() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 30.minutes)
            val shared = Path(testDir, "shared")
            deleteRecursively(shared)
            SystemFileSystem.sink(shared).close()

            keeper.deleteNow()

            assertEquals(listOf<Long?>(minutesFromBase(30)), wake.calls)
        }

    /** The area replaced by a plain file: every read and deletion in it fails. */
    private fun breakTheArea() {
        val shared = Path(testDir, "shared")
        deleteRecursively(shared)
        SystemFileSystem.sink(shared).close()
    }

    /**
     * The deletion at the deadline could not reach the copies: the countdown says they could not be deleted (and that
     * the next start tries again) rather than "being deleted" for ever, and the wake is left as it was.
     */
    @Test
    fun a_deletion_at_the_deadline_that_fails_says_so_and_leaves_the_wake() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 2.minutes)
            breakTheArea()

            advanceTimeBy(2.minutes.inWholeMilliseconds)
            runCurrent()

            assertEquals(SharedCopiesState.CouldNotDelete, keeper.state.value)
            assertEquals(listOf<Long?>(minutesFromBase(2)), wake.calls)
        }

    /** An area unreadable before the deadline says nothing about the copies: the countdown runs on. */
    @Test
    fun an_area_unreadable_before_the_deadline_leaves_the_countdown() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 2.minutes)
            breakTheArea()

            advanceTimeBy(1.minutes.inWholeMilliseconds)
            keeper.refresh()

            assertEquals(SharedCopiesState.Kept(minutesFromBase(2)), keeper.state.value)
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
