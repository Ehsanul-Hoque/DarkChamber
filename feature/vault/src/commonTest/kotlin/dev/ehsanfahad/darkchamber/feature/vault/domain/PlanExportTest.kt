package dev.ehsanfahad.darkchamber.feature.vault.domain

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.scrub.CouldNotCleanReason
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory
import dev.ehsanfahad.darkchamber.feature.vault.BytesRangeReader
import dev.ehsanfahad.darkchamber.feature.vault.data.RangeReaderPlanSource
import dev.ehsanfahad.darkchamber.feature.vault.png
import dev.ehsanfahad.darkchamber.feature.vault.text
import dev.ehsanfahad.darkchamber.feature.vault.time
import dev.ehsanfahad.darkchamber.feature.vault.unknownCritical
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Planning an export: every selected item read through its range reader — only its metadata structure
 * — and answered with what cleaning it means. The dialog shows what the plans add up to; the write
 * reuses each plan, never plans again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanExportTest {
    /** The vault's items, by id, served the way the vault serves them. */
    private class Items(
        private val files: Map<List<Byte>, ByteArray>,
    ) {
        val readers = mutableListOf<BytesRangeReader>()

        fun open(
            id: ByteArray,
            stillWanted: () -> Boolean,
        ): Outcome<PlanSource> {
            val bytes = files[id.toList()] ?: return Outcome.Err(VaultError.Io(NoSuchElementException("no such item")))
            val reader = BytesRangeReader(bytes).also { readers += it }
            return Outcome.Ok(RangeReaderPlanSource(reader, stillWanted))
        }
    }

    private val photo = byteArrayOf(1)
    private val notes = byteArrayOf(2)
    private val damaged = byteArrayOf(3)
    private val scan = byteArrayOf(4)

    private val files =
        mapOf(
            photo.toList() to png(text("Author", "someone")),
            notes.toList() to "just some notes".encodeToByteArray(),
            damaged.toList() to png(unknownCritical),
            scan.toList() to png(time),
        )

    private fun TestScope.planner(items: Items = Items(files)) =
        PlanExport(items::open, UnconfinedTestDispatcher(testScheduler))

    /** Each id handed over as its own array, as ids decoded from the catalog are. */
    private fun ids(vararg ids: ByteArray): List<ByteArray> = ids.map { it.copyOf() }

    private fun Outcome<ExportPlans>.plans(): ExportPlans = assertIs<Outcome.Ok<ExportPlans>>(this).value

    @Test
    fun a_photo_with_details_can_be_cleaned_and_says_what_it_holds() =
        runTest {
            val plans = planner()(ids(photo)).plans()

            val plan = assertIs<ItemPlan.Clean>(plans.planFor(photo.copyOf()))
            assertEquals(setOf(ScrubCategory.OwnerSerial), plan.plan.categories)
            assertEquals(setOf(ScrubCategory.OwnerSerial), plans.categories)
            assertEquals(1, plans.cleanable)
        }

    @Test
    fun a_file_the_scrubber_does_not_clean_leaves_as_stored() =
        runTest {
            val plans = planner()(ids(notes)).plans()

            assertEquals(ItemPlan.AsStored, plans.planFor(notes.copyOf()))
            assertEquals(1, plans.asStored)
            assertEquals(0, plans.cleanable)
            assertEquals(emptySet(), plans.categories)
        }

    @Test
    fun a_file_the_scrubber_cannot_plan_could_not_be_cleaned() =
        runTest {
            val plans = planner()(ids(damaged)).plans()

            assertEquals(ItemPlan.CouldNotClean(CouldNotCleanReason.Malformed), plans.planFor(damaged.copyOf()))
            assertEquals(1, plans.couldNotClean)
            assertEquals(0, plans.cleanable)
        }

    /** The dialog lists every kind found in any item, once. */
    @Test
    fun what_the_items_hold_is_merged_and_each_kind_of_item_counted() =
        runTest {
            val plans = planner()(ids(photo, notes, damaged, scan)).plans()

            assertEquals(setOf(ScrubCategory.OwnerSerial, ScrubCategory.DateTaken), plans.categories)
            assertEquals(2, plans.cleanable)
            assertEquals(1, plans.asStored)
            assertEquals(1, plans.couldNotClean)
            assertEquals(0, plans.unreadable)
        }

    /** "Checking N of M": one report per item planned, in order, ending at the total. */
    @Test
    fun progress_counts_each_item_planned() =
        runTest {
            val reports = mutableListOf<Pair<Int, Int>>()

            planner()(ids(photo, notes, scan)) { planned, total -> reports += planned to total }

            assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), reports)
        }

    /** The write asks for each item's plan by its id, which arrives as a different array each time. */
    @Test
    fun each_plan_is_kept_under_its_item_and_no_other() =
        runTest {
            val plans = planner()(ids(photo, notes)).plans()

            assertIs<ItemPlan.Clean>(plans.planFor(byteArrayOf(1)))
            assertEquals(ItemPlan.AsStored, plans.planFor(byteArrayOf(2)))
            assertNull(plans.planFor(byteArrayOf(9)))
        }

    /**
     * A lock while planning — the vault refuses the next open — ends planning: no plans, because a
     * dialog must not offer to export from a vault that is gone, and the readers already opened closed.
     */
    @Test
    fun a_lock_before_an_item_opens_ends_planning() =
        runTest {
            val items = Items(files)
            val reports = mutableListOf<Int>()
            val planner =
                PlanExport(
                    { id, wanted ->
                        if (id.contentEquals(notes)) Outcome.Err(VaultError.Stopped) else items.open(id, wanted)
                    },
                    UnconfinedTestDispatcher(testScheduler),
                )

            val result = planner(ids(photo, notes, scan)) { planned, _ -> reports += planned }

            assertEquals(Outcome.Err(VaultError.Stopped), result)
            assertEquals(listOf(1), reports, "planning stopped where the lock came")
            assertEquals(listOf(1), items.readers.map { it.closes }, "the photo's reader closed; the scan never opened")
        }

    /** A lock in the middle of an item's reads stops it as itself — never "could not be read". */
    @Test
    fun a_lock_in_the_middle_of_an_item_ends_planning() =
        runTest {
            val readers = mutableListOf<BytesRangeReader>()
            val planner =
                PlanExport(
                    { id, wanted ->
                        val reader = BytesRangeReader(files.getValue(id.toList())) { Outcome.Err(VaultError.Stopped) }
                        readers += reader
                        Outcome.Ok(RangeReaderPlanSource(reader, wanted))
                    },
                    UnconfinedTestDispatcher(testScheduler),
                )

            val result = planner(ids(photo, scan))

            assertEquals(Outcome.Err(VaultError.Stopped), result)
            assertEquals(listOf(1), readers.map { it.closes }, "the stopped reader closed; the next never opened")
        }

    /**
     * Cancel (or the screen going away) cancels the planning job: the reads stop at the next one, the
     * reader closes, the next item never opens, and no plans come back. The cancel is made from inside a
     * read, which is where it lands in use.
     */
    @Test
    fun cancelling_stops_planning_at_the_next_read() =
        runTest {
            val readers = mutableListOf<BytesRangeReader>()
            var job: Job? = null
            val planner =
                PlanExport(
                    { id, wanted ->
                        val reader =
                            BytesRangeReader(files.getValue(id.toList())) {
                                job?.cancel()
                                null
                            }
                        readers += reader
                        Outcome.Ok(RangeReaderPlanSource(reader, wanted))
                    },
                    UnconfinedTestDispatcher(testScheduler),
                )
            var result: Outcome<ExportPlans>? = null

            // Queued, not run at once, so `job` is set before the first read cancels it.
            job = launch { result = planner(ids(photo, scan)) }
            advanceUntilIdle()

            assertTrue(job.isCancelled)
            assertNull(result, "no plans")
            assertEquals(1, readers.size, "the next item never opened")
            assertEquals(1, readers.single().reads, "the read after the cancel was never made")
            assertEquals(1, readers.single().closes)
        }

    /** A cancel between two items opens no more: the next item's header is not even decrypted. */
    @Test
    fun cancelling_between_items_opens_no_more() =
        runTest {
            val items = Items(files)
            var job: Job? = null
            val planner = planner(items)

            job = launch { planner(ids(photo, scan)) { _, _ -> job?.cancel() } }
            advanceUntilIdle()

            assertTrue(job.isCancelled)
            assertEquals(1, items.readers.size, "only the photo was opened")
            assertEquals(1, items.readers.single().closes)
        }

    /**
     * An item whose header fails its check is counted on its own — never "can be cleaned", never "as
     * stored" — and carries the error, so the dialog can say it could not be verified. The rest plan on.
     */
    @Test
    fun an_item_that_fails_its_check_at_open_is_counted_apart() =
        runTest {
            val items = Items(files)
            val planner =
                PlanExport(
                    { id, wanted ->
                        if (id.contentEquals(photo)) {
                            Outcome.Err(VaultError.Crypto.IntegrityFailure)
                        } else {
                            items.open(id, wanted)
                        }
                    },
                    UnconfinedTestDispatcher(testScheduler),
                )

            val plans = planner(ids(photo, scan)).plans()

            assertEquals(ItemPlan.Unreadable(VaultError.Crypto.IntegrityFailure), plans.planFor(photo.copyOf()))
            assertEquals(1, plans.unreadable)
            assertEquals(1, plans.cleanable, "the scan planned on")
            assertEquals(setOf(ScrubCategory.DateTaken), plans.categories, "nothing found in a file that was not read")
        }

    /** A chunk that fails its check part-way through the plan's reads is the same: counted apart, reader closed. */
    @Test
    fun an_item_that_fails_its_check_while_read_is_counted_apart() =
        runTest {
            val readers = mutableListOf<BytesRangeReader>()
            val planner =
                PlanExport(
                    { id, wanted ->
                        val reader =
                            BytesRangeReader(
                                files.getValue(id.toList()),
                            ) { Outcome.Err(VaultError.Crypto.IntegrityFailure) }
                        readers += reader
                        Outcome.Ok(RangeReaderPlanSource(reader, wanted))
                    },
                    UnconfinedTestDispatcher(testScheduler),
                )

            val plans = planner(ids(photo)).plans()

            assertEquals(ItemPlan.Unreadable(VaultError.Crypto.IntegrityFailure), plans.planFor(photo.copyOf()))
            assertEquals(0, plans.cleanable)
            assertEquals(listOf(1), readers.map { it.closes })
        }

    /** An item gone from the vault (deleted on another screen) is counted apart as well, with its error. */
    @Test
    fun an_item_no_longer_in_the_vault_is_counted_apart() =
        runTest {
            val missing = byteArrayOf(9)

            val plans = planner()(ids(missing, notes)).plans()

            val plan = assertIs<ItemPlan.Unreadable>(plans.planFor(missing.copyOf()))
            assertIs<VaultError.Io>(plan.error)
            assertEquals(1, plans.unreadable)
            assertEquals(1, plans.asStored)
        }

    /** The reader each plan opened is closed once the plan is made. */
    @Test
    fun every_reader_is_closed_after_planning() =
        runTest {
            val items = Items(files)

            planner(items)(ids(photo, notes, damaged, scan))

            assertEquals(listOf(1, 1, 1, 1), items.readers.map { it.closes })
        }
}
