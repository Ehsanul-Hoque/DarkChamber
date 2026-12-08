package dev.ehsanfahad.darkchamber.feature.vault.domain

import dev.ehsanfahad.darkchamber.core.model.NotSavedKind
import dev.ehsanfahad.darkchamber.core.model.NotSavedReason
import dev.ehsanfahad.darkchamber.core.model.NotSavedReporter
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.scrub.ScrubEdit
import dev.ehsanfahad.darkchamber.core.scrub.ScrubFormat
import dev.ehsanfahad.darkchamber.core.scrub.ScrubPlan
import dev.ehsanfahad.darkchamber.feature.vault.DiskFull
import dev.ehsanfahad.darkchamber.feature.vault.FakeExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.FakeVaultItems
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [WriteExport]: each item read whole through the vault into its own file, cleaned or as stored. */
@OptIn(ExperimentalCoroutinesApi::class)
class WriteExportTest {
    private val photoId = byteArrayOf(1)
    private val notesId = byteArrayOf(2)

    /** 1,000 bytes that differ from their neighbours, so a dropped or moved range shows. */
    private val photo = ByteArray(1000) { (it % 251).toByte() }
    private val notes = ByteArray(300) { (it % 7 + 1).toByte() }

    /** Drops bytes 100 until 200 and writes three bytes over 500 until 503. */
    private val photoPlan =
        ScrubPlan(
            ScrubFormat.Png,
            listOf(ScrubEdit(100, 200, ByteArray(0)), ScrubEdit(500, 503, byteArrayOf(9, 9, 9))),
            emptySet(),
        )
    private val cleanedPhoto =
        photo.copyOfRange(0, 100) + photo.copyOfRange(200, 500) + byteArrayOf(9, 9, 9) + photo.copyOfRange(503, 1000)

    private val contents = mapOf(photoId.toList() to photo, notesId.toList() to notes)

    /** The vault writing an item's plaintext in pieces of [piece] bytes, as the codec releases chunks. */
    private fun writeInPieces(
        bytes: ByteArray,
        sink: RawSink,
        piece: Int = 128,
    ) {
        var at = 0
        while (at < bytes.size) {
            val end = minOf(at + piece, bytes.size)
            val buffer = Buffer().apply { write(bytes, at, end) }
            sink.write(buffer, buffer.size)
            at = end
        }
    }

    private fun vault(): FakeVaultItems =
        FakeVaultItems(
            onOpenWanted = { id, sink, _ ->
                writeInPieces(contents.getValue(id.toList()), sink)
                Outcome.Ok(Unit)
            },
        )

    private val photoEntry = ExportEntry(photoId.copyOf(), ExportItem("photo.png", "image/png"), 1000, photoPlan)
    private val notesEntry = ExportEntry(notesId.copyOf(), ExportItem("notes.txt", "text/plain"), 300, null)

    /** A result with [count] exported and nothing else. */
    private fun exported(count: Int) =
        ExportResult(
            exported = count,
            couldNotVerify = 0,
            outOfSpace = 0,
            couldNotExport = 0,
            notFinished = 0,
        )

    /** Every report made, as (kind, reason, count). */
    private val reports = mutableListOf<Triple<NotSavedKind, NotSavedReason, Int>>()
    private val reporter = NotSavedReporter { kind, reason, count -> reports += Triple(kind, reason, count) }

    @Test
    fun `a cleaned item's file holds the cleaned bytes and an item left as stored holds its own`() =
        runTest {
            val destination = FakeExportDestination()
            val write = WriteExport(vault(), reporter, UnconfinedTestDispatcher(testScheduler))

            val result = write(listOf(photoEntry, notesEntry), destination, userStopped = { false })

            assertEquals(listOf("photo.png", "notes.txt"), destination.asked)
            assertContentEquals(cleanedPhoto, destination.file("photo.png").bytes)
            assertContentEquals(notes, destination.file("notes.txt").bytes)
            assertEquals(exported(2), result)
        }

    @Test
    fun `each finished file is closed and none is deleted`() =
        runTest {
            val destination = FakeExportDestination()
            WriteExport(vault(), reporter, UnconfinedTestDispatcher(testScheduler))(
                listOf(photoEntry, notesEntry),
                destination,
                userStopped = { false },
            )

            assertEquals(2, destination.files.size)
            assertTrue(destination.files.all { it.closed }, "a finished file was left open")
            assertTrue(destination.files.none { it.deleteAsks > 0 }, "a finished file was deleted")
        }

    @Test
    fun `the destination is closed once the export ends`() =
        runTest {
            for (entries in listOf(listOf(photoEntry), emptyList())) {
                val destination = FakeExportDestination()
                WriteExport(vault(), reporter, UnconfinedTestDispatcher(testScheduler))(
                    entries,
                    destination,
                    userStopped = { false },
                )
                assertEquals(1, destination.closes, "for ${entries.size} entries")
            }
        }

    @Test
    fun `progress counts the bytes read over the items' sizes and ends at the total`() =
        runTest {
            val progress = mutableListOf<ExportProgress>()
            WriteExport(vault(), reporter, UnconfinedTestDispatcher(testScheduler))(
                listOf(photoEntry, notesEntry),
                FakeExportDestination(),
                userStopped = { false },
                onProgress = { progress += it },
            )

            assertTrue(progress.isNotEmpty())
            assertTrue(progress.all { it.total == 1300L }, "the total is the items' sizes")
            assertEquals(progress.map { it.written }.sorted(), progress.map { it.written }, "progress went back")
            assertTrue(progress.any { it.written in 1L until 1000L }, "no progress inside the first item")
            assertEquals(1300L, progress.last().written)
        }

    @Test
    fun `progress says which file is being written counted from one`() =
        runTest {
            val progress = mutableListOf<ExportProgress>()
            WriteExport(vault(), reporter, UnconfinedTestDispatcher(testScheduler))(
                listOf(photoEntry, notesEntry),
                FakeExportDestination(),
                userStopped = { false },
                onProgress = { progress += it },
            )

            assertTrue(progress.all { it.files == 2 })
            assertTrue(progress.filter { it.written <= 1000L }.all { it.file == 1 }, "the photo's bytes")
            assertTrue(progress.filter { it.written > 1000L }.all { it.file == 2 }, "the notes' bytes")
            assertEquals(2, progress.last().file)
        }

    @Test
    fun `a finished export reports nothing`() =
        runTest {
            WriteExport(vault(), reporter, UnconfinedTestDispatcher(testScheduler))(
                listOf(photoEntry, notesEntry),
                FakeExportDestination(),
                userStopped = { false },
            )

            assertTrue(reports.isEmpty())
        }

    @Test
    fun `the vault is asked with a stop that holds while nothing has stopped`() =
        runTest {
            var asked: Boolean? = null
            val items =
                FakeVaultItems(
                    onOpenWanted = { id, sink, stillWanted ->
                        asked = stillWanted()
                        writeInPieces(contents.getValue(id.toList()), sink)
                        Outcome.Ok(Unit)
                    },
                )
            WriteExport(items, reporter, UnconfinedTestDispatcher(testScheduler))(
                listOf(notesEntry),
                FakeExportDestination(),
                userStopped = { false },
            )

            assertEquals(true, asked)
            assertFalse(reports.any { it.second == NotSavedReason.Locked })
        }

    // Failures, each for an item being cleaned and one left as stored, followed by an item that goes well.

    private val clipId = byteArrayOf(3)
    private val clip = ByteArray(200) { 5 }
    private val clipEntry = ExportEntry(clipId.copyOf(), ExportItem("clip.mp4", "video/mp4"), 200, null)

    /** The item that fails, once cleaned and once as stored. */
    private val failing = listOf(photoEntry, notesEntry)

    private fun bytesOf(id: ByteArray): ByteArray =
        if (id.contentEquals(clipId)) clip else contents.getValue(id.toList())

    /**
     * A vault that writes the first `upTo` bytes of the failing item (all of it, when `null`) and then answers
     * `answer`, and reads [clip] whole. A sink that throws is answered as the codec answers it: `Io` around it.
     */
    private fun vaultFailing(
        upTo: Int?,
        answer: Outcome<Unit>,
    ): FakeVaultItems =
        FakeVaultItems(
            onOpenWanted = { id, sink, _ ->
                val bytes = bytesOf(id)
                try {
                    if (id.contentEquals(clipId)) {
                        writeInPieces(bytes, sink)
                        Outcome.Ok(Unit)
                    } else {
                        writeInPieces(bytes.copyOf(upTo ?: bytes.size), sink)
                        answer
                    }
                } catch (e: IOException) {
                    Outcome.Err(VaultError.Io(e))
                }
            },
        )

    private fun result(
        exported: Int = 0,
        couldNotVerify: Int = 0,
        outOfSpace: Int = 0,
        couldNotExport: Int = 0,
        notFinished: Int = 0,
    ) = ExportResult(exported, couldNotVerify, outOfSpace, couldNotExport, notFinished)

    /** Writes [entry] then [clipEntry] from [items] into [destination]. */
    private suspend fun TestScope.export(
        items: FakeVaultItems,
        entry: ExportEntry,
        destination: FakeExportDestination = FakeExportDestination(),
    ): ExportResult =
        WriteExport(items, reporter, UnconfinedTestDispatcher(testScheduler))(
            listOf(entry, clipEntry),
            destination,
            userStopped = { false },
        )

    @Test
    fun `a check that fails partway deletes the file and the export goes on`() =
        runTest {
            for (entry in failing) {
                val destination = FakeExportDestination()
                val items = vaultFailing(upTo = 150, answer = Outcome.Err(VaultError.Crypto.IntegrityFailure))

                val result = export(items, entry, destination)

                assertTrue(destination.file(entry.item.name).deleted, "${entry.item.name} was kept")
                assertContentEquals(clip, destination.file("clip.mp4").bytes)
                assertEquals(result(exported = 1, couldNotVerify = 1), result, entry.item.name)
            }
        }

    @Test
    fun `a whole-file check that fails after the last byte deletes the file`() =
        runTest {
            for (entry in failing) {
                val destination = FakeExportDestination()
                val items = vaultFailing(upTo = null, answer = Outcome.Err(VaultError.Crypto.IntegrityFailure))

                val result = export(items, entry, destination)

                assertTrue(destination.file(entry.item.name).deleted, "${entry.item.name} was kept")
                assertEquals(result(exported = 1, couldNotVerify = 1), result, entry.item.name)
            }
        }

    @Test
    fun `a container too damaged to check counts as not verified`() =
        runTest {
            for (entry in failing) {
                val destination = FakeExportDestination()
                val items = vaultFailing(upTo = 0, answer = Outcome.Err(VaultError.Crypto.MalformedContainer))

                val result = export(items, entry, destination)

                assertTrue(destination.file(entry.item.name).deleted)
                assertEquals(result(exported = 1, couldNotVerify = 1), result, entry.item.name)
            }
        }

    @Test
    fun `a failed write to the destination deletes the file and counts it as not exported`() =
        runTest {
            for (entry in failing) {
                val destination =
                    FakeExportDestination(writeFailures = mapOf(entry.item.name to (40L to IOException("gone"))))
                val items = vaultFailing(upTo = null, answer = Outcome.Ok(Unit))

                val result = export(items, entry, destination)

                assertTrue(destination.file(entry.item.name).deleted, "${entry.item.name} was kept")
                assertContentEquals(clip, destination.file("clip.mp4").bytes)
                assertEquals(result(exported = 1, couldNotExport = 1), result, entry.item.name)
            }
        }

    @Test
    fun `a destination that runs out of space deletes the file and says so`() =
        runTest {
            for (entry in failing) {
                val destination = FakeExportDestination(writeFailures = mapOf(entry.item.name to (40L to DiskFull())))
                val items = vaultFailing(upTo = null, answer = Outcome.Ok(Unit))

                val result = export(items, entry, destination)

                assertTrue(destination.file(entry.item.name).deleted, "${entry.item.name} was kept")
                assertEquals(result(exported = 1, outOfSpace = 1), result, entry.item.name)
            }
        }

    @Test
    fun `a failure the destination never threw is not read as its full disk`() =
        runTest {
            // The vault's own read failing: whatever it carries, only the destination can say its disk is full.
            for (entry in failing) {
                val destination = FakeExportDestination()
                val items = vaultFailing(upTo = 20, answer = Outcome.Err(VaultError.Io(DiskFull())))

                val result = export(items, entry, destination)

                assertTrue(destination.file(entry.item.name).deleted)
                assertEquals(result(exported = 1, couldNotExport = 1), result, entry.item.name)
            }
        }

    @Test
    fun `a file the destination could not create is counted by why and the export goes on`() =
        runTest {
            val answers =
                listOf(
                    VaultError.Storage.Full to result(exported = 1, outOfSpace = 1),
                    VaultError.Io(IOException("refused")) to result(exported = 1, couldNotExport = 1),
                )
            for (entry in failing) {
                for ((error, expected) in answers) {
                    val destination = FakeExportDestination(createFailures = mapOf(entry.item.name to error))
                    val items = vaultFailing(upTo = null, answer = Outcome.Ok(Unit))

                    val result = export(items, entry, destination)

                    assertEquals(listOf("clip.mp4"), destination.files.map { it.name }, "a file was made for $error")
                    assertEquals(expected, result, "${entry.item.name}: $error")
                }
            }
        }

    @Test
    fun `a cleaned file that came out shorter than its stored size is deleted and not exported`() =
        runTest {
            // The stored size is a plain index column; a read that ends early is no clean file, however it ended.
            val destination = FakeExportDestination()
            val items = vaultFailing(upTo = 900, answer = Outcome.Ok(Unit))

            val result = export(items, photoEntry, destination)

            assertTrue(destination.file("photo.png").deleted)
            assertEquals(result(exported = 1, couldNotExport = 1), result)
        }

    @Test
    fun `a file whose last write fails as it is closed is deleted and the destination says why`() =
        runTest {
            for (entry in failing) {
                val destination = FakeExportDestination(closeFailures = mapOf(entry.item.name to DiskFull()))
                val items = vaultFailing(upTo = null, answer = Outcome.Ok(Unit))

                val result = export(items, entry, destination)

                assertTrue(destination.file(entry.item.name).deleted, "${entry.item.name} was kept")
                assertEquals(result(exported = 1, outOfSpace = 1), result, entry.item.name)
            }
        }

    @Test
    fun `a destination failing with something other than an I-O error deletes the file and the export goes on`() =
        runTest {
            // A provider's own exception, on a write and on the close that flushes the last one.
            val providers =
                listOf<(String) -> FakeExportDestination>(
                    { name -> FakeExportDestination(writeFailures = mapOf(name to (40L to IllegalStateException()))) },
                    { name -> FakeExportDestination(closeFailures = mapOf(name to UnsupportedOperationException())) },
                )
            for (entry in failing) {
                for (provider in providers) {
                    val destination = provider(entry.item.name)
                    val items = vaultFailing(upTo = null, answer = Outcome.Ok(Unit))

                    val result = runCatching { export(items, entry, destination) }.getOrNull()

                    assertEquals(result(exported = 1, couldNotExport = 1), result, entry.item.name)
                    assertTrue(destination.file(entry.item.name).deleted, "${entry.item.name} was kept")
                    assertTrue(reports.isEmpty(), "a failure was reported as a lock")
                }
            }
        }

    @Test
    fun `an object in a format version this app cannot read is counted as not exported`() =
        runTest {
            for (entry in failing) {
                val destination = FakeExportDestination()
                val items = vaultFailing(upTo = 0, answer = Outcome.Err(VaultError.Crypto.UnsupportedFormatVersion))

                val result = export(items, entry, destination)

                assertTrue(destination.file(entry.item.name).deleted)
                assertEquals(result(exported = 1, couldNotExport = 1), result, entry.item.name)
            }
        }

    @Test
    fun `failures while the export runs on are not reported for later`() =
        runTest {
            export(vaultFailing(upTo = 150, answer = Outcome.Err(VaultError.Crypto.IntegrityFailure)), photoEntry)

            assertTrue(reports.isEmpty(), "the result screen tells these")
        }

    // Stops: the user's, and a lock's.

    private var userStop = false

    /**
     * A vault that writes half of [stoppingId] and then stops as it would: [stop] runs (the user pressing stop, or
     * the vault locking), and the read answers [VaultError.Stopped] once the caller's predicate says so or when
     * [locks] — a lock is the vault's own answer, whatever the caller wants. Every other item is read whole.
     */
    private fun vaultStopping(
        stoppingId: ByteArray,
        locks: Boolean,
        stop: () -> Unit = {},
    ): FakeVaultItems =
        FakeVaultItems(
            onOpenWanted = { id, sink, stillWanted ->
                val bytes = bytesOf(id)
                if (id.contentEquals(stoppingId)) {
                    writeInPieces(bytes.copyOf(bytes.size / 2), sink)
                    stop()
                    if (locks || !stillWanted()) Outcome.Err(VaultError.Stopped) else Outcome.Ok(Unit)
                } else {
                    writeInPieces(bytes, sink)
                    Outcome.Ok(Unit)
                }
            },
        )

    private suspend fun TestScope.exportAll(
        items: FakeVaultItems,
        entries: List<ExportEntry>,
        destination: FakeExportDestination,
    ): ExportResult =
        WriteExport(items, reporter, UnconfinedTestDispatcher(testScheduler))(
            entries,
            destination,
            userStopped = { userStop },
        )

    @Test
    fun `a stop deletes the file being written makes no more and reports nothing`() =
        runTest {
            for (entry in failing) {
                userStop = false
                reports.clear()
                val destination = FakeExportDestination()
                val items = vaultStopping(entry.id, locks = false, stop = { userStop = true })

                val result = exportAll(items, listOf(entry, clipEntry), destination)

                assertEquals(listOf(entry.item.name), destination.asked, "a file was made after the stop")
                assertTrue(destination.file(entry.item.name).deleted)
                assertEquals(result(notFinished = 2), result)
                assertTrue(reports.isEmpty(), "the user stopped it: the screen tells them")
            }
        }

    @Test
    fun `a lock deletes the file being written makes no more and reports what was not finished`() =
        runTest {
            for (entry in failing) {
                reports.clear()
                val destination = FakeExportDestination()

                val result = exportAll(vaultStopping(entry.id, locks = true), listOf(entry, clipEntry), destination)

                assertEquals(listOf(entry.item.name), destination.asked, "a file was made after the lock")
                assertTrue(destination.file(entry.item.name).deleted)
                assertEquals(result(notFinished = 2), result)
                assertEquals(listOf(Triple(NotSavedKind.Export, NotSavedReason.Locked, 2)), reports)
            }
        }

    @Test
    fun `a lock also reports the failures already met since it takes the result screen with it`() =
        runTest {
            val songEntry = ExportEntry(byteArrayOf(4), ExportItem("song.m4a", "audio/mp4"), 50, null)
            val docEntry = ExportEntry(byteArrayOf(5), ExportItem("doc.pdf", "application/pdf"), 50, null)
            val destination =
                FakeExportDestination(
                    createFailures = mapOf("song.m4a" to VaultError.Storage.Full),
                    writeFailures = mapOf("notes.txt" to (10L to IOException("gone"))),
                )
            val items =
                FakeVaultItems(
                    onOpenWanted = { id, sink, _ ->
                        when {
                            id.contentEquals(photoId) -> {
                                writeInPieces(photo.copyOf(100), sink)
                                Outcome.Err(VaultError.Crypto.IntegrityFailure)
                            }

                            id.contentEquals(clipId) -> {
                                Outcome.Err(VaultError.Stopped)
                            }

                            else -> {
                                try {
                                    writeInPieces(bytesOf(id), sink)
                                    Outcome.Ok(Unit)
                                } catch (e: IOException) {
                                    Outcome.Err(VaultError.Io(e))
                                }
                            }
                        }
                    },
                )

            val entries = listOf(photoEntry, notesEntry, songEntry, clipEntry, docEntry)
            val result = exportAll(items, entries, destination)

            assertEquals(result(couldNotVerify = 1, outOfSpace = 1, couldNotExport = 1, notFinished = 2), result)
            assertEquals(
                setOf(
                    Triple(NotSavedKind.Export, NotSavedReason.Locked, 2),
                    Triple(NotSavedKind.Export, NotSavedReason.CouldNotVerify, 1),
                    Triple(NotSavedKind.Export, NotSavedReason.OutOfSpace, 1),
                    Triple(NotSavedKind.Export, NotSavedReason.CouldNotSave, 1),
                ),
                reports.toSet(),
            )
            assertEquals(4, reports.size, "a reason was reported twice")
        }

    @Test
    fun `a stop between files finishes the one written and starts no other`() =
        runTest {
            val destination = FakeExportDestination()
            val items =
                FakeVaultItems(
                    onOpenWanted = { id, sink, _ ->
                        writeInPieces(bytesOf(id), sink)
                        userStop = true
                        Outcome.Ok(Unit)
                    },
                )

            val result = exportAll(items, listOf(notesEntry, clipEntry), destination)

            assertEquals(listOf("notes.txt"), destination.asked)
            assertFalse(destination.file("notes.txt").deleted)
            assertEquals(result(exported = 1, notFinished = 1), result)
        }

    @Test
    fun `the screen's job ending mid-export stops it and reports what was not finished`() =
        runTest {
            val destination = FakeExportDestination()
            lateinit var job: Job
            val items = vaultStopping(photoId, locks = false, stop = { job.cancel() })
            // On the test's own scheduler, so `job` is assigned before the export starts.
            job =
                launch {
                    exportAll(items, listOf(photoEntry, clipEntry), destination)
                }
            advanceUntilIdle()

            assertTrue(job.isCancelled)
            assertEquals(listOf("photo.png"), destination.asked)
            assertTrue(destination.file("photo.png").deleted)
            assertEquals(1, destination.closes)
            assertEquals(listOf(Triple(NotSavedKind.Export, NotSavedReason.Locked, 2)), reports)
        }

    @Test
    fun `the screen going as the last file finishes still reports the failures met before it`() =
        runTest {
            lateinit var job: Job
            val items =
                FakeVaultItems(
                    onOpenWanted = { id, sink, _ ->
                        if (id.contentEquals(photoId)) {
                            writeInPieces(photo.copyOf(100), sink)
                            Outcome.Err(VaultError.Crypto.IntegrityFailure)
                        } else {
                            writeInPieces(bytesOf(id), sink)
                            job.cancel()
                            Outcome.Ok(Unit)
                        }
                    },
                )
            job =
                launch {
                    exportAll(items, listOf(photoEntry, notesEntry), FakeExportDestination())
                }
            advanceUntilIdle()

            assertTrue(job.isCancelled)
            assertEquals(listOf(Triple(NotSavedKind.Export, NotSavedReason.CouldNotVerify, 1)), reports)
        }

    @Test
    fun `a stop is known by its type and never by what a failure says`() =
        runTest {
            val destination = FakeExportDestination()
            val items = vaultFailing(upTo = 10, answer = Outcome.Err(VaultError.Io(IllegalStateException("Stopped"))))

            val result = exportAll(items, listOf(photoEntry, clipEntry), destination)

            assertEquals(result(exported = 1, couldNotExport = 1), result)
            assertTrue(reports.isEmpty())
        }

    @Test
    fun `a file whose delete is refused still counts as not exported`() =
        runTest {
            val destination =
                FakeExportDestination(
                    writeFailures = mapOf("photo.png" to (40L to IOException("gone"))),
                    refusesDelete = setOf("photo.png"),
                )

            val items = vaultFailing(upTo = null, answer = Outcome.Ok(Unit))

            val result = exportAll(items, listOf(photoEntry, clipEntry), destination)

            assertEquals(1, destination.file("photo.png").deleteAsks)
            assertEquals(result(exported = 1, couldNotExport = 1), result)
        }

    @Test
    fun `a lock whose file would not delete still reports it as not finished`() =
        runTest {
            val destination = FakeExportDestination(refusesDelete = setOf("photo.png"))

            val result = exportAll(vaultStopping(photoId, locks = true), listOf(photoEntry, clipEntry), destination)

            assertEquals(1, destination.file("photo.png").deleteAsks)
            assertEquals(result(notFinished = 2), result)
            assertEquals(listOf(Triple(NotSavedKind.Export, NotSavedReason.Locked, 2)), reports)
        }
}
