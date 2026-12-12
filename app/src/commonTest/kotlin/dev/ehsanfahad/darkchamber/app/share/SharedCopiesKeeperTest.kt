package dev.ehsanfahad.darkchamber.app.share

import dev.ehsanfahad.darkchamber.app.DirectoryVaultRootResolver
import dev.ehsanfahad.darkchamber.app.VaultRootResolver
import dev.ehsanfahad.darkchamber.app.export.ShareDestination
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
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
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * The root's keeper of the shared copies: what the countdown shows, the deadline a hand-over sets, the lock that gives
 * up a share no app was picked for, Delete now, and the deletion at the deadline while the app runs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedCopiesKeeperTest {
    private val testDir = Path(SystemTemporaryDirectory, "skt-${Random.nextULong()}")
    private val area = VaultStorage(testDir).sharedCopies

    @AfterTest
    fun cleanup() = deleteRecursively(testDir)

    /** The keeper on the test's clock: [BASE] plus virtual time. */
    private fun TestScope.keeper(): SharedCopiesKeeper =
        SharedCopiesKeeper(
            area = area,
            now = { BASE + testScheduler.currentTime },
            mainContext = StandardTestDispatcher(testScheduler),
        )

    /** A copy in the area with some bytes in it, as a share leaves one. */
    private fun aCopy(): SharedCopy {
        val copy = assertIs<Outcome.Ok<SharedCopy>>(area.beginShare().create("photo.jpg")).value
        copy.sink().buffered().use { it.writeString("cleaned bytes") }
        return copy
    }

    private fun copiesLeft(): Int = assertIs<Outcome.Ok<List<SharedCopy>>>(area.list()).value.size

    // Where the keeper's area comes from.

    /** The app's keeper uses the vault folder's own `shared/` — the one the start-up check and the deadline use. */
    @Test
    fun the_apps_keeper_keeps_its_copies_in_the_vault_folder() =
        runTest {
            val keeper = sharedCopiesKeeper(DirectoryVaultRootResolver(testDir), StandardTestDispatcher(testScheduler))

            val share = keeper.shareOfOne()
            keeper.handedOver(share, 5.minutes)

            assertEquals(1, copiesLeft())
            assertNotNull(area.deadline())
        }

    /** A vault folder that cannot be resolved leaves a keeper with nothing to keep — never a crash at start. */
    @Test
    fun an_unusable_vault_folder_gives_a_keeper_with_nothing() =
        runTest {
            val broken =
                object : VaultRootResolver {
                    override fun resolve(): Outcome<Path> =
                        Outcome.Err(VaultError.Io(IllegalStateException("no folder")))
                }
            val keeper = sharedCopiesKeeper(broken, StandardTestDispatcher(testScheduler))

            keeper.refresh()

            assertEquals(null, keeper.newShare())
            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    // What there is, read from the area.

    @Test
    fun no_copies_show_nothing() =
        runTest {
            val keeper = keeper()

            keeper.refresh()

            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    /** Copies with their deadline ahead: the countdown shows it. */
    @Test
    fun copies_inside_their_deadline_are_kept_and_shown() =
        runTest {
            aCopy()
            area.setDeadline(BASE + 4.minutes.inWholeMilliseconds)
            val keeper = keeper()

            keeper.refresh()

            assertEquals(SharedCopiesState.Kept(BASE + 4.minutes.inWholeMilliseconds), keeper.state.value)
            assertEquals(1, copiesLeft())
        }

    /** Copies past their deadline go as the keeper reads them, as at the start of the app. */
    @Test
    fun copies_past_their_deadline_are_deleted_as_they_are_read() =
        runTest {
            aCopy()
            area.setDeadline(BASE - 1)
            val keeper = keeper()

            keeper.refresh()

            assertEquals(SharedCopiesState.None, keeper.state.value)
            assertEquals(0, copiesLeft())
        }

    /** Without a usable area — the vault's folder could not be resolved — there is nothing to show or keep. */
    @Test
    fun without_an_area_there_is_nothing() =
        runTest {
            val keeper = SharedCopiesKeeper(null, { BASE }, StandardTestDispatcher(testScheduler))

            keeper.refresh()

            assertEquals(SharedCopiesState.None, keeper.state.value)
            assertEquals(null, keeper.newShare())
        }

    // A hand-over and its deadline.

    /** A share begun through the keeper, with one copy written. */
    private fun SharedCopiesKeeper.shareOfOne(): ShareDestination {
        val share = assertNotNull(newShare())
        val file = assertIs<Outcome.Ok<ExportFile>>(share.create(ExportItem("photo.jpg", "image/jpeg"))).value
        file.sink.buffered().use { it.writeString("cleaned bytes") }
        return share
    }

    private fun minutesFromBase(minutes: Int) = BASE + minutes.minutes.inWholeMilliseconds

    /** Picked: the copies are kept for the time chosen, counted from the pick, and the countdown shows it. */
    @Test
    fun a_hand_over_keeps_the_copies_for_the_time_chosen() =
        runTest {
            val keeper = keeper()
            val share = keeper.shareOfOne()

            assertTrue(keeper.handedOver(share, 5.minutes))

            assertEquals(minutesFromBase(5), area.deadline())
            assertEquals(SharedCopiesState.Kept(minutesFromBase(5)), keeper.state.value)
        }

    /** A second share while copies are kept: the later deadline stands — never the earlier. */
    @Test
    fun a_second_share_keeps_the_later_deadline() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 30.minutes)
            keeper.handedOver(keeper.shareOfOne(), 2.minutes)
            assertEquals(minutesFromBase(30), area.deadline(), "a shorter keep does not cut an earlier share's")

            keeper.handedOver(keeper.shareOfOne(), 30.minutes)
            assertEquals(minutesFromBase(30), area.deadline())
        }

    @Test
    fun a_second_share_with_a_longer_keep_moves_the_deadline_out() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 2.minutes)
            keeper.handedOver(keeper.shareOfOne(), 15.minutes)

            assertEquals(minutesFromBase(15), area.deadline())
            assertEquals(SharedCopiesState.Kept(minutesFromBase(15)), keeper.state.value)
        }

    /** A deadline further out than any share keeps (the clock set back) is not believed: it extends nothing. */
    @Test
    fun a_deadline_not_believed_is_not_kept_by_a_new_share() =
        runTest {
            area.setDeadline(minutesFromBase(90))
            val keeper = keeper()

            keeper.handedOver(keeper.shareOfOne(), 5.minutes)

            assertEquals(minutesFromBase(5), area.deadline())
        }

    /** A pick that came after the share was given up hands nothing over: no deadline, nothing shown. */
    @Test
    fun a_pick_after_the_share_was_given_up_sets_nothing() =
        runTest {
            val keeper = keeper()
            val share = keeper.shareOfOne()
            share.discard()

            assertFalse(keeper.handedOver(share, 5.minutes))

            assertEquals(null, area.deadline())
            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    // A lock, Delete now, and the deadline.

    /**
     * A lock before an app was picked gives that share up — no app will read its copies — while a share already
     * handed over keeps its copies to their deadline: its receiver may still be reading.
     */
    @Test
    fun a_lock_gives_up_a_share_not_handed_over_and_keeps_one_that_was() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 5.minutes)
            val pending = keeper.shareOfOne()
            assertEquals(2, copiesLeft())

            keeper.lock()

            assertEquals(1, copiesLeft(), "the handed-over copy stays, the pending one goes")
            assertEquals(emptyList(), pending.copies())
            assertEquals(SharedCopiesState.Kept(minutesFromBase(5)), keeper.state.value)
        }

    /** Delete now takes every copy — handed over or not — and the deadline; the countdown goes. */
    @Test
    fun delete_now_deletes_every_copy() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 30.minutes)
            val pending = keeper.shareOfOne()

            keeper.deleteNow()

            assertEquals(0, copiesLeft())
            assertEquals(null, area.deadline())
            assertEquals(SharedCopiesState.None, keeper.state.value)
            assertFalse(keeper.handedOver(pending, 5.minutes), "a share being prepared was given up with them")
        }

    /** A Delete now that could not delete says so — the copies are not claimed gone. */
    @Test
    fun a_delete_now_that_fails_says_so() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 30.minutes)
            val shared = Path(testDir, "shared")
            deleteRecursively(shared)
            SystemFileSystem.sink(shared).close()

            keeper.deleteNow()

            assertEquals(SharedCopiesState.CouldNotDelete, keeper.state.value)
        }

    /** While the app runs, the copies go at their deadline — not a moment before — and the countdown with them. */
    @Test
    fun the_deadline_deletes_the_copies_while_the_app_runs() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 2.minutes)

            advanceTimeBy(2.minutes.inWholeMilliseconds - 1)
            runCurrent()
            assertEquals(1, copiesLeft(), "a moment before the deadline")

            advanceTimeBy(1)
            runCurrent()
            assertEquals(0, copiesLeft())
            assertEquals(SharedCopiesState.None, keeper.state.value)
        }

    /** A later share moves the deletion out with its deadline. */
    @Test
    fun a_later_deadline_moves_the_deletion_out() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 2.minutes)
            keeper.handedOver(keeper.shareOfOne(), 15.minutes)

            advanceTimeBy(3.minutes.inWholeMilliseconds)
            runCurrent()
            assertEquals(2, copiesLeft(), "past the first share's time, inside the second's")

            advanceTimeBy(12.minutes.inWholeMilliseconds)
            runCurrent()
            assertEquals(0, copiesLeft())
        }

    /** Copies found when the keeper reads the area are deleted at their deadline too. */
    @Test
    fun copies_found_at_the_start_go_at_their_deadline() =
        runTest {
            aCopy()
            area.setDeadline(minutesFromBase(1))
            val keeper = keeper()
            keeper.refresh()

            advanceTimeBy(1.minutes.inWholeMilliseconds)
            runCurrent()

            assertEquals(0, copiesLeft())
            assertEquals(SharedCopiesState.None, keeper.state.value)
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
