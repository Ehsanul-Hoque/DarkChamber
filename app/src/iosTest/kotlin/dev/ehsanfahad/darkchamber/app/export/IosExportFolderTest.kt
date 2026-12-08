package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readString
import kotlinx.io.writeString
import platform.Foundation.NSUUID
import platform.posix.ENOENT
import platform.posix.strerror
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Writing an export into a folder on iOS, where the app makes each file itself. A temporary folder
 * stands in for the one the user picked; the picker and the security-scoped access around a real
 * folder need an iPhone.
 */
class IosExportFolderTest {
    private lateinit var folder: Path

    @BeforeTest
    fun setUp() {
        folder = Path(SystemTemporaryDirectory, "export-folder-${NSUUID().UUIDString}")
        SystemFileSystem.createDirectories(folder)
    }

    @AfterTest
    fun tearDown() {
        SystemFileSystem.list(folder).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(folder)
    }

    private fun names(): Set<String> = SystemFileSystem.list(folder).map { it.name }.toSet()

    private fun read(name: String): String =
        SystemFileSystem.source(Path(folder, name)).buffered().use { it.readString() }

    private fun ExportFile.write(text: String) {
        sink.write(Buffer().apply { writeString(text) }, text.length.toLong())
        sink.close()
    }

    private fun created(result: Outcome<ExportFile>): ExportFile = assertIs<Outcome.Ok<ExportFile>>(result).value

    @Test
    fun a_file_is_written_under_its_stored_name() {
        val destination = iosFolderDestination(folder.toString())

        created(destination.create(ExportItem("IMG_1.jpg", "image/jpeg"))).write("the photo")

        assertEquals(setOf("IMG_1.jpg"), names())
        assertEquals("the photo", read("IMG_1.jpg"))
    }

    /** A file already in the folder is never written over: the new one is numbered beside it. */
    @Test
    fun a_name_already_in_the_folder_is_numbered_and_the_old_file_kept() {
        SystemFileSystem.sink(Path(folder, "IMG_1.jpg")).buffered().use { it.writeString("theirs") }
        val destination = iosFolderDestination(folder.toString())

        created(destination.create(ExportItem("IMG_1.jpg", "image/jpeg"))).write("ours")

        assertEquals(setOf("IMG_1.jpg", "IMG_1 (1).jpg"), names())
        assertEquals("theirs", read("IMG_1.jpg"))
        assertEquals("ours", read("IMG_1 (1).jpg"))
    }

    @Test
    fun two_items_of_one_name_in_one_export_both_arrive() {
        val destination = iosFolderDestination(folder.toString())

        created(destination.create(ExportItem("scan.pdf", "application/pdf"))).write("first")
        created(destination.create(ExportItem("scan.pdf", "application/pdf"))).write("second")

        assertEquals("first", read("scan.pdf"))
        assertEquals("second", read("scan (1).pdf"))
    }

    @Test
    fun a_name_with_a_slash_stays_in_the_folder() {
        val destination = iosFolderDestination(folder.toString())

        created(destination.create(ExportItem("../outside.txt", "text/plain"))).write("kept in")

        assertEquals(setOf(".._outside.txt"), names())
    }

    /** A stopped or failed write deletes its file; one already deleted answers that nothing went. */
    @Test
    fun deleting_a_file_removes_it_from_the_folder() {
        val destination = iosFolderDestination(folder.toString())
        val file = created(destination.create(ExportItem("clip.mp4", "video/mp4")))
        file.sink.write(Buffer().apply { writeString("part of a clip") }, 14)

        assertTrue(file.delete())
        assertEquals(emptySet(), names())
        assertFalse(file.delete(), "nothing left to delete")
    }

    /**
     * A folder that is gone fails the file as an I/O error — never a crash, never a file elsewhere —
     * at the first try, carrying the platform's own reason: only "already there" sends the search to
     * the next name, and the reason is what lets a full disk be named as one.
     */
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun a_folder_that_is_gone_fails_the_file_with_the_platform_reason() {
        val destination = iosFolderDestination(Path(folder, "gone").toString())

        val result = destination.create(ExportItem("IMG_1.jpg", "image/jpeg"))

        val error = assertIs<VaultError.Io>(assertIs<Outcome.Err>(result).error)
        val reason = strerror(ENOENT)!!.toKString()
        assertTrue(
            error.cause.message
                .orEmpty()
                .contains(reason),
            "the platform's reason is kept: ${error.cause.message}",
        )
        assertEquals(emptySet(), names())
    }

    @Test
    fun closing_the_destination_releases_the_folder() {
        var released = false

        iosFolderDestination(folder.toString(), release = { released = true }).close()

        assertTrue(released)
    }
}
