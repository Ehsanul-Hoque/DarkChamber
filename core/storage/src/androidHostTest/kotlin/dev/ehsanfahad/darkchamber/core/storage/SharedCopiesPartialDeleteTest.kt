package dev.ehsanfahad.darkchamber.core.storage

import dev.ehsanfahad.darkchamber.core.model.Outcome
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import java.io.File
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A deletion of the whole area that fails part-way must fail towards deleting: the deadline goes first, so copies left
 * behind have none — and the next start deletes copies with none. Host only: folders made read-only through the JVM
 * are what make copies refuse to go.
 */
class SharedCopiesPartialDeleteTest {
    private val root = Path(SystemTemporaryDirectory, "dc-shared-partial-${Random.nextULong()}")
    private val shares = (0 until SHARES).map { "s%02d".format(it) }

    @AfterTest
    fun cleanup() {
        for (share in shares) File(root.toString(), "shared/$share").setWritable(true)
        File(root.toString()).deleteRecursively()
    }

    @Test
    fun a_delete_all_that_fails_part_way_leaves_no_deadline() {
        // A listing's order is the file system's: with this many shares that will not go, one comes before the
        // deadline in any order but the few that start with the deadline itself.
        val tokens = ArrayDeque(shares.flatMap { listOf(it, "copy") })
        val copies = VaultStorage(root, SystemFileSystem) { tokens.removeFirst() }.sharedCopies
        for (share in shares) {
            val copy = assertIs<Outcome.Ok<SharedCopy>>(copies.beginShare().create("$share.txt")).value
            copy.sink().close()
        }
        copies.setDeadline(10_000L)
        for (share in shares) assertTrue(File(root.toString(), "shared/$share").setWritable(false), share)

        val answer = copies.deleteAll()

        assertIs<Outcome.Err>(answer, "copies that will not go are reported")
        assertEquals(null, copies.deadline(), "the deadline went first")
    }

    private companion object {
        const val SHARES = 30
    }
}
