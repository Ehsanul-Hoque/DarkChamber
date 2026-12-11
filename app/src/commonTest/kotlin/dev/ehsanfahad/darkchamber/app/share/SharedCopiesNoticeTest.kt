package dev.ehsanfahad.darkchamber.app.share

import dev.ehsanfahad.darkchamber.app.export.ShareDestination
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.storage.SharedCopy
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
 * The keeper tells the platform's notice whatever its countdown shows — so the notification appears at a pick, moves
 * with a later share, says so when Delete now fails, and goes once the copies are gone.
 */
class SharedCopiesNoticeTest {
    private val testDir = Path(SystemTemporaryDirectory, "snt-${Random.nextULong()}")
    private val area = VaultStorage(testDir).sharedCopies

    @AfterTest
    fun cleanup() = deleteRecursively(testDir)

    private class RecordingNotice : SharedCopiesNotice {
        val shown = mutableListOf<SharedCopiesState>()

        override fun show(state: SharedCopiesState) {
            shown += state
        }
    }

    private val notice = RecordingNotice()

    private fun TestScope.keeper(): SharedCopiesKeeper =
        SharedCopiesKeeper(
            area = area,
            now = { BASE + testScheduler.currentTime },
            mainContext = StandardTestDispatcher(testScheduler),
            notice = notice,
        )

    private fun SharedCopiesKeeper.shareOfOne(): ShareDestination {
        val share = assertNotNull(newShare())
        val file = assertIs<Outcome.Ok<ExportFile>>(share.create(ExportItem("photo.jpg", "image/jpeg"))).value
        file.sink.buffered().use { it.writeString("cleaned bytes") }
        return share
    }

    private fun kept(minutes: Int) = SharedCopiesState.Kept(BASE + minutes.minutes.inWholeMilliseconds)

    @Test
    fun a_pick_and_a_later_share_show_their_deadline() =
        runTest {
            val keeper = keeper()

            keeper.handedOver(keeper.shareOfOne(), 2.minutes)
            keeper.handedOver(keeper.shareOfOne(), 15.minutes)

            assertEquals(listOf<SharedCopiesState>(kept(2), kept(15)), notice.shown)
        }

    @Test
    fun delete_now_takes_the_notice_away() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 5.minutes)

            keeper.deleteNow()

            assertEquals(listOf(kept(5), SharedCopiesState.None), notice.shown)
        }

    @Test
    fun a_delete_now_that_fails_says_so_there_too() =
        runTest {
            val keeper = keeper()
            keeper.handedOver(keeper.shareOfOne(), 5.minutes)
            val shared = Path(testDir, "shared")
            deleteRecursively(shared)
            SystemFileSystem.sink(shared).close()

            keeper.deleteNow()

            assertEquals(listOf(kept(5), SharedCopiesState.CouldNotDelete), notice.shown)
        }

    /** A wake that finds the copies past their deadline deletes them and takes the notice away. */
    @Test
    fun copies_deleted_at_their_deadline_take_the_notice_away() =
        runTest {
            val copy = assertIs<Outcome.Ok<SharedCopy>>(area.beginShare().create("photo.jpg")).value
            copy.sink().buffered().use { it.writeString("cleaned bytes") }
            area.setDeadline(BASE - 1)

            keeper().refresh()

            assertEquals(listOf<SharedCopiesState>(SharedCopiesState.None), notice.shown)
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
