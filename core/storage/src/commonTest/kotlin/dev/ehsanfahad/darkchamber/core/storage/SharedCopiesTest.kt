package dev.ehsanfahad.darkchamber.core.storage

import dev.ehsanfahad.darkchamber.core.model.Outcome
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlinx.io.write
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The shared copies' area against the real file layer on a fresh temp root — host and simulator alike. A copy is
 * plaintext the user chose to hand out; what these tests pin is where it may be, what removes it, and what must
 * leave it alone.
 */
class SharedCopiesTest {
    private val roots = mutableListOf<Path>()

    private fun freshRoot(): Path {
        val root = Path(SystemTemporaryDirectory, "dc-shared-test-${Random.nextULong()}")
        roots += root
        return root
    }

    @AfterTest
    fun cleanup() {
        for (root in roots) deleteRecursively(root)
    }

    private fun deleteRecursively(path: Path) {
        val md = SystemFileSystem.metadataOrNull(path) ?: return
        if (md.isDirectory) {
            for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        }
        SystemFileSystem.delete(path, mustExist = false)
    }

    private fun exists(path: Path): Boolean = SystemFileSystem.metadataOrNull(path) != null

    private fun <T> Outcome<T>.ok(): T =
        when (this) {
            is Outcome.Ok -> value
            is Outcome.Err -> error("expected Ok, was $error")
        }

    private fun SharedCopy.write(bytes: ByteArray) {
        sink().buffered().use { it.write(bytes) }
    }

    private fun SharedCopy.read(): ByteArray = SystemFileSystem.source(path).buffered().use { it.readByteArray() }

    @Test
    fun construction_creates_the_shared_dir_beside_tmp() {
        val root = freshRoot()

        VaultStorage(root)

        assertEquals(true, SystemFileSystem.metadataOrNull(Path(root, "shared"))?.isDirectory)
    }

    @Test
    fun a_copy_carries_its_own_name_inside_a_folder_of_its_own_under_shared() {
        val root = freshRoot()
        val copies = VaultStorage(root).sharedCopies

        val copy = copies.create("Holiday photo.jpg").ok()

        assertEquals("Holiday photo.jpg", copy.path.name)
        val folder = copy.path.parent!!
        assertEquals(Path(root, "shared"), folder.parent, "one folder down from shared/")
    }

    @Test
    fun two_copies_of_one_name_coexist_with_their_own_bytes() {
        val copies = VaultStorage(freshRoot()).sharedCopies

        val first = copies.create("report.pdf").ok()
        first.write(byteArrayOf(1, 2, 3))
        val second = copies.create("report.pdf").ok()
        second.write(byteArrayOf(9))

        assertNotEquals(first.path, second.path)
        assertContentEquals(byteArrayOf(1, 2, 3), first.read())
        assertContentEquals(byteArrayOf(9), second.read())
        val listed = copies.list().ok().map { it.path }
        assertEquals(setOf(first.path, second.path), listed.toSet())
    }

    @Test
    fun a_name_that_could_reach_another_folder_is_refused() {
        val copies = VaultStorage(freshRoot()).sharedCopies

        for (name in listOf("", ".", "..", "a/b", "../escape.txt", "a\\b", "nul${Char(0)}.txt")) {
            assertFailsWith<IllegalArgumentException>("refused: ${name.length} chars") { copies.create(name) }
        }
    }

    @Test
    fun deleting_a_copy_removes_it_and_its_folder_and_leaves_the_others() {
        val copies = VaultStorage(freshRoot()).sharedCopies
        val gone = copies.create("a.txt").ok().also { it.write(byteArrayOf(1)) }
        val kept = copies.create("b.txt").ok().also { it.write(byteArrayOf(2)) }

        assertEquals(Outcome.Ok(Unit), gone.delete())

        assertFalse(exists(gone.path), "the copy")
        assertFalse(exists(gone.path.parent!!), "its folder")
        assertTrue(exists(kept.path))
        assertEquals(listOf(kept.path), copies.list().ok().map { it.path })
        assertEquals(Outcome.Ok(Unit), gone.delete(), "idempotent")
    }

    @Test
    fun delete_all_empties_the_area() {
        val root = freshRoot()
        val copies = VaultStorage(root).sharedCopies
        val one = copies.create("a.txt").ok().also { it.write(byteArrayOf(1)) }
        val two = copies.create("b.txt").ok().also { it.write(byteArrayOf(2)) }

        assertEquals(Outcome.Ok(Unit), copies.deleteAll())

        assertFalse(exists(one.path))
        assertFalse(exists(two.path))
        assertEquals(emptyList(), SystemFileSystem.list(Path(root, "shared")).toList())
        assertEquals(emptyList(), copies.list().ok())
    }

    private fun writeRawDeadline(
        root: Path,
        text: String,
    ) {
        SystemFileSystem.sink(Path(root, "shared", "deadline")).buffered().use { it.write(text.encodeToByteArray()) }
    }

    @Test
    fun the_deadline_reads_back_and_a_later_one_replaces_it() {
        val copies = VaultStorage(freshRoot()).sharedCopies

        assertEquals(Outcome.Ok(Unit), copies.setDeadline(1_796_750_000_123L))
        assertEquals(1_796_750_000_123L, copies.deadline())
        assertEquals(Outcome.Ok(Unit), copies.setDeadline(1_796_750_600_000L))
        assertEquals(1_796_750_600_000L, copies.deadline())
    }

    @Test
    fun writing_the_deadline_leaves_no_temporary_file_behind() {
        val root = freshRoot()
        val copies = VaultStorage(root).sharedCopies

        copies.setDeadline(5_000L)
        copies.setDeadline(6_000L)

        assertEquals(listOf("deadline"), SystemFileSystem.list(Path(root, "shared")).map { it.name })
    }

    @Test
    fun no_deadline_reads_as_none_and_so_does_one_that_is_not_a_number() {
        val root = freshRoot()
        val copies = VaultStorage(root).sharedCopies
        assertEquals(null, copies.deadline(), "absent")

        for (text in listOf("", "soon", "12x", " 12", "-5")) {
            writeRawDeadline(root, text)
            assertEquals(null, copies.deadline(), "'$text'")
        }
    }

    @Test
    fun a_deadline_still_ahead_keeps_the_copies_and_is_answered() {
        val copies = VaultStorage(freshRoot()).sharedCopies
        val copy = copies.create("a.txt").ok().also { it.write(byteArrayOf(1)) }
        copies.setDeadline(10_000L)

        assertEquals(Outcome.Ok(10_000L), copies.deleteIfPast(nowMillis = 9_999L, latestMillis = 10_000L))

        assertTrue(exists(copy.path))
        assertEquals(10_000L, copies.deadline())
    }

    @Test
    fun a_deadline_further_ahead_than_any_share_keeps_its_copies_is_not_believed() {
        val root = freshRoot()
        val copies = VaultStorage(root).sharedCopies
        val copy = copies.create("a.txt").ok().also { it.write(byteArrayOf(1)) }
        copies.setDeadline(10_001L)

        assertEquals(Outcome.Ok(null), copies.deleteIfPast(nowMillis = 9_000L, latestMillis = 10_000L))

        assertFalse(exists(copy.path))
        assertEquals(emptyList(), SystemFileSystem.list(Path(root, "shared")).toList())
    }

    @Test
    fun a_deadline_reached_or_passed_deletes_everything() {
        for (now in listOf(10_000L, 10_001L, 99_999_999L)) {
            val root = freshRoot()
            val copies = VaultStorage(root).sharedCopies
            val copy = copies.create("a.txt").ok().also { it.write(byteArrayOf(1)) }
            copies.setDeadline(10_000L)

            val answer = copies.deleteIfPast(nowMillis = now, latestMillis = Long.MAX_VALUE)
            assertEquals(Outcome.Ok(null), answer, "now $now")

            assertFalse(exists(copy.path), "now $now")
            assertEquals(emptyList(), SystemFileSystem.list(Path(root, "shared")).toList(), "now $now")
        }
    }

    @Test
    fun copies_with_a_missing_or_unreadable_deadline_are_deleted() {
        for (deadline in listOf(null, "", "soon")) {
            val root = freshRoot()
            val copies = VaultStorage(root).sharedCopies
            val copy = copies.create("a.txt").ok().also { it.write(byteArrayOf(1)) }
            if (deadline != null) writeRawDeadline(root, deadline)

            assertEquals(
                Outcome.Ok(null),
                copies.deleteIfPast(nowMillis = 1L, latestMillis = Long.MAX_VALUE),
                "deadline '$deadline'",
            )

            assertFalse(exists(copy.path), "deadline '$deadline'")
            assertEquals(emptyList(), SystemFileSystem.list(Path(root, "shared")).toList())
        }
    }

    @Test
    fun a_deadline_ahead_with_no_copies_left_is_cleared() {
        val root = freshRoot()
        val copies = VaultStorage(root).sharedCopies
        copies.setDeadline(10_000L)

        assertEquals(Outcome.Ok(null), copies.deleteIfPast(nowMillis = 1L, latestMillis = Long.MAX_VALUE))

        assertEquals(null, copies.deadline())
        assertEquals(emptyList(), SystemFileSystem.list(Path(root, "shared")).toList())
    }

    @Test
    fun delete_all_clears_the_deadline_too() {
        val copies = VaultStorage(freshRoot()).sharedCopies
        copies.create("a.txt").ok().write(byteArrayOf(1))
        copies.setDeadline(10_000L)

        copies.deleteAll()

        assertEquals(null, copies.deadline())
    }

    @Test
    fun a_negative_deadline_is_refused() {
        val copies = VaultStorage(freshRoot()).sharedCopies

        assertFailsWith<IllegalArgumentException> { copies.setDeadline(-1L) }
    }

    @Test
    fun a_folder_name_already_taken_is_skipped() {
        // Taken twice over for the second copy: only a loop, not a single retry, reaches "other".
        val tokens = ArrayDeque(listOf("same", "same", "same", "other"))
        val root = freshRoot()
        val copies = VaultStorage(root, SystemFileSystem) { tokens.removeFirst() }.sharedCopies

        val first = copies.create("a.txt").ok()
        val second = copies.create("a.txt").ok()

        assertEquals(Path(root, "shared", "same", "a.txt"), first.path)
        assertEquals(Path(root, "shared", "other", "a.txt"), second.path)
    }

    // shared/ replaced by a plain file: every operation under it fails, and each must say so rather than report
    // success over copies it never reached.
    private fun brokenArea(): Pair<Path, SharedCopies> {
        val root = freshRoot()
        val copies = VaultStorage(root).sharedCopies
        val area = Path(root, "shared")
        SystemFileSystem.delete(area)
        SystemFileSystem.sink(area).buffered().use { it.write(byteArrayOf(0)) }
        return root to copies
    }

    @Test
    fun failures_under_an_unusable_area_are_reported_not_swallowed() {
        val (_, copies) = brokenArea()

        assertTrue(copies.create("a.txt") is Outcome.Err, "create")
        assertTrue(copies.list() is Outcome.Err, "list")
        assertTrue(copies.deleteAll() is Outcome.Err, "deleteAll")
        assertTrue(copies.setDeadline(5L) is Outcome.Err, "setDeadline")
        assertTrue(copies.deleteIfPast(1L, Long.MAX_VALUE) is Outcome.Err, "deleteIfPast")
        assertEquals(null, copies.deadline(), "deadline")
    }

    @Test
    fun a_deadline_that_is_a_folder_reads_as_none() {
        val root = freshRoot()
        val copies = VaultStorage(root).sharedCopies
        SystemFileSystem.createDirectories(Path(root, "shared", "deadline"))

        assertEquals(null, copies.deadline())
    }

    @Test
    fun the_lock_purge_of_tmp_leaves_shared_copies_alone() {
        val storage = VaultStorage(freshRoot())
        val copy =
            storage.sharedCopies
                .create("clip.mp4")
                .ok()
                .also { it.write(byteArrayOf(7)) }

        assertEquals(Outcome.Ok(Unit), storage.purgeTmp())

        assertContentEquals(byteArrayOf(7), copy.read())
    }
}
