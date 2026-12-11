package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.storage.SharedCopy
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Where a share's copies are written: into the vault's shared copies' area, one per file, under the item's own name
 * made safe, each a file the receiving app can be handed — and nothing else of the vault's.
 */
class ShareDestinationTest {
    private val testDir = Path(SystemTemporaryDirectory, "sdt-${Random.nextULong()}")
    private val area = VaultStorage(testDir).sharedCopies

    @AfterTest
    fun cleanup() = deleteRecursively(testDir)

    private val photo = ExportItem("IMG_20261204_101500.jpg", "image/jpeg")

    /** Creates [item]'s copy in [destination] and writes [content] into it, as the export's writer does. */
    private fun written(
        destination: ShareDestination,
        item: ExportItem = photo,
        content: String = "cleaned bytes",
    ): ExportFile {
        val file = assertIs<Outcome.Ok<ExportFile>>(destination.create(item)).value
        file.sink.buffered().use { it.writeString(content) }
        return file
    }

    /** What is on disk in the area: each copy's file name and its text. */
    private fun onDisk(): List<Pair<String, String>> =
        assertIs<Outcome.Ok<List<SharedCopy>>>(area.list())
            .value
            .map { it.path.name to SystemFileSystem.source(it.path).buffered().use { s -> s.readString() } }
            .sortedBy { it.second }

    @Test
    fun a_copy_is_written_into_the_area_under_the_items_name() {
        val destination = ShareDestination(area.beginShare())

        written(destination)

        assertEquals(listOf("IMG_20261204_101500.jpg" to "cleaned bytes"), onDisk())
        val copy = destination.copies().single()
        assertEquals("IMG_20261204_101500.jpg", copy.copy.path.name)
        assertEquals("image/jpeg", copy.mime)
    }

    /** Two items with one name leave together, each under that name — the receiving app shows both as named. */
    @Test
    fun equal_names_in_one_share_coexist() {
        val destination = ShareDestination(area.beginShare())

        written(destination, content = "first")
        written(destination, content = "second")

        assertEquals(
            listOf("IMG_20261204_101500.jpg" to "first", "IMG_20261204_101500.jpg" to "second"),
            onDisk(),
        )
        assertEquals(2, destination.copies().size)
    }

    /**
     * A stored name is the item's own, unchanged, except where it could not be a file's name inside its folder: a
     * slash, a backslash and a NUL become "_", and a name naming no file ("", ".", "..") becomes "_".
     */
    @Test
    fun a_name_that_could_leave_its_folder_is_kept_inside_it() {
        val share = area.beginShare()
        val destination = ShareDestination(share)
        val names = listOf("/../etc/passwd", "a\\b.txt", "a" + Char(0) + "b.txt", "", "..")

        for (name in names) written(destination, ExportItem(name, "text/plain"), content = name)

        val expected = listOf("_.._etc_passwd", "a_b.txt", "a_b.txt", "_", "_")
        assertEquals(expected, destination.copies().map { it.copy.path.name })
        for (shared in destination.copies()) {
            val folder = shared.copy.path.parent
            val shareFolder = Path(testDir, "shared", share.id)
            assertEquals(shareFolder, folder?.parent, "every copy sits in a folder of its own in the share's")
        }
    }

    /** A file the writer gives up on is deleted, and is no longer one of the share's copies to hand over. */
    @Test
    fun a_deleted_partial_leaves_the_area_and_the_share() {
        val destination = ShareDestination(area.beginShare())
        written(destination, content = "kept")
        val partial = written(destination, content = "cut short")

        assertTrue(partial.delete())

        assertEquals(listOf("IMG_20261204_101500.jpg" to "kept"), onDisk())
        assertEquals(1, destination.copies().size)
    }

    /** The end of the writing is not the end of the share: the copies stay for the hand-off. */
    @Test
    fun closing_keeps_the_copies() {
        val destination = ShareDestination(area.beginShare())
        written(destination)

        destination.close()

        assertEquals(1, onDisk().size)
        assertEquals(1, destination.copies().size)
    }

    @Test
    fun a_copy_that_cannot_be_created_says_so() {
        deleteRecursively(Path(testDir, "shared"))
        SystemFileSystem.sink(Path(testDir, "shared")).close()
        val destination = ShareDestination(area.beginShare())

        assertIs<VaultError.Io>(assertIs<Outcome.Err>(destination.create(photo)).error)
        assertEquals(emptyList(), destination.copies())
    }

    /** A failure the platform did not call out of space is a plain I/O failure, as for Save to…. */
    @Test
    fun a_write_failure_is_named_as_save_to_names_it() {
        val failure = IOException("the disk went away")

        val error = assertIs<VaultError.Io>(ShareDestination(area.beginShare()).failureOf(failure))

        assertSame(failure, error.cause)
    }

    /**
     * A share whose app was never picked — nothing picked, or a lock first — is discarded: its own copies go, and an
     * earlier share's, already handed over and still inside their time, stay.
     */
    @Test
    fun discarding_a_share_deletes_its_own_copies_only() {
        val earlier = ShareDestination(area.beginShare())
        written(earlier, content = "handed over earlier")
        assertTrue(earlier.handOver())
        val share = ShareDestination(area.beginShare())
        written(share, content = "first")
        written(share, ExportItem("notes.md", "text/markdown"), content = "second")

        share.discard()

        assertEquals(listOf("IMG_20261204_101500.jpg" to "handed over earlier"), onDisk())
        assertEquals(emptyList(), share.copies())
        assertEquals(1, earlier.copies().size)
    }

    /** Once an app was picked, the copies are the receiver's to read until their time is up: a lock deletes none. */
    @Test
    fun a_share_handed_over_is_not_discarded() {
        val share = ShareDestination(area.beginShare())
        written(share)

        assertTrue(share.handOver())
        share.discard()

        assertEquals(1, onDisk().size)
        assertEquals(1, share.copies().size)
    }

    /**
     * Where the platform keeps nothing once its sheet closes, the share is released then: its own copies go, handed
     * over or not, and an earlier share's stay.
     */
    @Test
    fun releasing_a_share_deletes_its_own_copies_even_handed_over() {
        val earlier = ShareDestination(area.beginShare())
        written(earlier, content = "handed over earlier")
        assertTrue(earlier.handOver())
        val share = ShareDestination(area.beginShare())
        written(share, content = "this one")
        assertTrue(share.handOver())

        share.release()

        assertEquals(listOf("IMG_20261204_101500.jpg" to "handed over earlier"), onDisk())
        assertEquals(emptyList(), share.copies())
    }

    /** A share released before any pick goes the same way, and a pick after it hands over nothing. */
    @Test
    fun releasing_a_share_still_waiting_deletes_its_copies() {
        val share = ShareDestination(area.beginShare())
        written(share)

        share.release()

        assertEquals(emptyList(), onDisk())
        assertEquals(false, share.handOver())
    }

    /** The chooser can still answer after a lock discarded the share: that late pick hands over nothing. */
    @Test
    fun a_pick_after_the_share_was_discarded_hands_over_nothing() {
        val share = ShareDestination(area.beginShare())
        written(share)
        share.discard()

        assertEquals(false, share.handOver())
        assertEquals(emptyList(), share.copies())
        assertEquals(emptyList(), onDisk())
    }

    /**
     * A share takes copies only while it is being written: once discarded (a lock mid-write) or handed over, a create
     * is refused as stopped and leaves nothing behind.
     */
    @Test
    fun a_share_discarded_or_handed_over_takes_no_more_copies() {
        val discarded = ShareDestination(area.beginShare())
        discarded.discard()
        assertEquals(VaultError.Stopped, assertIs<Outcome.Err>(discarded.create(photo)).error)

        val handedOver = ShareDestination(area.beginShare())
        written(handedOver, content = "handed over")
        handedOver.handOver()
        assertEquals(VaultError.Stopped, assertIs<Outcome.Err>(handedOver.create(photo)).error)

        assertEquals(listOf("IMG_20261204_101500.jpg" to "handed over"), onDisk())
        assertEquals(1, handedOver.copies().size)
    }

    /**
     * A lock can land while a copy is being created, off the main thread: the copy made after the share was discarded
     * deletes itself and answers stopped, so no copy outlives a share nobody received.
     */
    @Test
    fun a_copy_created_as_the_share_is_discarded_deletes_itself() {
        lateinit var share: ShareDestination
        share =
            ShareDestination(createCopy = { name ->
                area.beginShare().create(name).also { share.discard() }
            })

        assertEquals(VaultError.Stopped, assertIs<Outcome.Err>(share.create(photo)).error)

        assertEquals(emptyList(), onDisk())
        assertEquals(emptyList(), share.copies())
    }

    /** A copy whose file cannot be opened is no copy: the failure is answered, and its folder does not stay. */
    @Test
    fun a_copy_that_cannot_be_opened_leaves_nothing() {
        val share =
            ShareDestination(createCopy = { name ->
                area.beginShare().create(name).also { created ->
                    // The folder goes between its creation and the open, so the open fails.
                    deleteRecursively(assertIs<Outcome.Ok<SharedCopy>>(created).value.path.parent!!)
                    SystemFileSystem.sink(created.value.path.parent!!).close()
                }
            })

        assertIs<VaultError.Io>(assertIs<Outcome.Err>(share.create(photo)).error)

        assertEquals(emptyList(), SystemFileSystem.list(Path(testDir, "shared")))
        assertEquals(emptyList(), share.copies())
    }

    private fun deleteRecursively(path: Path) {
        val md = SystemFileSystem.metadataOrNull(path) ?: return
        if (md.isDirectory) for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        SystemFileSystem.delete(path, mustExist = false)
    }
}
