package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The platform-neutral half of an export's destination: what a save-as and a folder each allow, what
 * deleting a file does, and how a failure is named. The pickers and the providers behind them are
 * glue over these, checked on a device.
 */
class ExportDestinationsTest {
    private val item = ExportItem("IMG_20261204_101500.jpg", "image/jpeg")

    /** A sink that remembers being closed, and can refuse to close. */
    private class WatchedSink(
        private val failOnClose: Boolean = false,
    ) : RawSink {
        var closed = false

        override fun write(
            source: Buffer,
            byteCount: Long,
        ) = source.skip(byteCount)

        override fun flush() = Unit

        override fun close() {
            closed = true
            if (failOnClose) throw IOException("close refused")
        }
    }

    private fun file(): ExportFile = OpenedExportFile(WatchedSink()) { true }

    /**
     * A save-as is the one file the user named. A second item has nowhere to go, so it is refused —
     * never opened again, which would write it over the first.
     */
    @Test
    fun a_save_as_destination_holds_one_file() {
        var opens = 0
        val destination =
            OneFileDestination(open = {
                opens++
                Outcome.Ok(file())
            })

        assertIs<Outcome.Ok<ExportFile>>(destination.create(item))
        val second = destination.create(item)

        assertEquals(1, opens, "the named file is opened once")
        val error = assertIs<Outcome.Err>(second).error
        assertIs<VaultError.Io>(error)
    }

    @Test
    fun a_save_as_that_cannot_be_opened_says_why() {
        val destination = OneFileDestination(open = { Outcome.Err(VaultError.Storage.Full) })

        assertEquals(Outcome.Err(VaultError.Storage.Full), destination.create(item))
    }

    /** The name and type go to the platform exactly as the vault stored them. */
    @Test
    fun a_folder_creates_each_file_under_its_stored_name_and_type() {
        val asked = mutableListOf<Pair<String, String>>()
        val destination =
            FolderDestination(createFile = { name, mime ->
                asked += name to mime
                Outcome.Ok(file())
            })

        destination.create(item)
        destination.create(ExportItem("notes.md", "text/markdown"))

        assertEquals(listOf("IMG_20261204_101500.jpg" to "image/jpeg", "notes.md" to "text/markdown"), asked)
    }

    @Test
    fun closing_a_destination_releases_its_grant() {
        var released = 0
        OneFileDestination(open = { Outcome.Ok(file()) }, release = { released++ }).close()
        FolderDestination(createFile = { _, _ -> Outcome.Ok(file()) }, release = { released++ }).close()

        assertEquals(2, released)
    }

    /**
     * Android's save dialog creates the (empty) file the moment the user picks. An export that ends
     * before writing it — a lock straight after the pick — must not leave that empty file behind; one
     * that wrote it leaves it to the writer.
     */
    @Test
    fun a_save_as_never_written_is_deleted_when_the_export_ends() {
        var discarded = 0
        OneFileDestination(
            open = { Outcome.Ok(file()) },
            discardUnused = {
                discarded++
                true
            },
        ).close()
        assertEquals(1, discarded, "the unwritten file goes")

        val used =
            OneFileDestination(
                open = { Outcome.Ok(file()) },
                discardUnused = {
                    discarded++
                    true
                },
            )
        used.create(item)
        used.close()
        assertEquals(1, discarded, "a file the export opened is the writer's to keep or delete")
    }

    @Test
    fun a_discard_that_throws_does_not_escape_the_close() {
        OneFileDestination(
            open = { Outcome.Ok(file()) },
            discardUnused = { throw IllegalStateException("gone") },
        ).close()
    }

    /** A file is closed before it is deleted: a provider may refuse to delete a file still open. */
    @Test
    fun deleting_a_file_closes_it_first() {
        val sink = WatchedSink()
        var closedWhenDeleted: Boolean? = null
        val file =
            OpenedExportFile(sink) {
                closedWhenDeleted = sink.closed
                true
            }

        assertTrue(file.delete())
        assertEquals(true, closedWhenDeleted)
    }

    @Test
    fun deleting_answers_what_the_platform_said() {
        assertFalse(OpenedExportFile(WatchedSink()) { false }.delete())
    }

    /** A delete that throws is a refusal the caller reports, never an exception across the seam. */
    @Test
    fun a_delete_that_throws_reads_as_not_deleted() {
        assertFalse(OpenedExportFile(WatchedSink()) { throw IllegalStateException("gone") }.delete())
    }

    /** A sink that will not close does not stop the delete — leaving the partial file would be worse. */
    @Test
    fun a_sink_that_will_not_close_is_still_deleted() {
        var deleted = false
        val file =
            OpenedExportFile(WatchedSink(failOnClose = true)) {
                deleted = true
                true
            }

        assertTrue(file.delete())
        assertTrue(deleted)
    }

    /**
     * A write failure is out of space only when the platform said so; anything else is a plain I/O
     * failure carrying what happened. (The platform's own out-of-space report is checked where it
     * can be made: on the simulator, and on a device for Android.)
     */
    @Test
    fun a_failure_the_platform_did_not_call_out_of_space_is_io() {
        val failure = IOException("the provider went away")
        val destination = FolderDestination(createFile = { _, _ -> Outcome.Ok(file()) })

        val error = assertIs<VaultError.Io>(destination.failureOf(failure))
        assertSame(failure, error.cause)
        assertIs<VaultError.Io>(OneFileDestination(open = { Outcome.Ok(file()) }).failureOf(failure))
        assertIs<VaultError.Io>(exportFailure(IllegalStateException("no space left, says a message")))
    }
}
