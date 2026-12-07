package dev.ehsanfahad.darkchamber.feature.vault.domain

import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.scrub.CouldNotCleanReason
import dev.ehsanfahad.darkchamber.core.scrub.ScrubEdit
import dev.ehsanfahad.darkchamber.core.scrub.ScrubFormat
import dev.ehsanfahad.darkchamber.core.scrub.ScrubPlan
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** [selectForExport]: how each planned item leaves, or why it does not. */
class SelectExportTest {
    private val cleanPlan = ScrubPlan(ScrubFormat.Png, listOf(ScrubEdit(10, 20, ByteArray(0))), emptySet())

    private val clean = byteArrayOf(1)
    private val stored = byteArrayOf(2)
    private val uncleanable = byteArrayOf(3)
    private val unverified = byteArrayOf(4)
    private val malformed = byteArrayOf(5)
    private val unreadable = byteArrayOf(6)
    private val newer = byteArrayOf(7)

    // Planned under their own arrays; selected under fresh copies — ids are decoded afresh each time.
    private val plans =
        ExportPlans(
            listOf(
                clean.copyOf() to ItemPlan.Clean(cleanPlan),
                stored.copyOf() to ItemPlan.AsStored,
                uncleanable.copyOf() to ItemPlan.CouldNotClean(CouldNotCleanReason.Malformed),
                unverified.copyOf() to ItemPlan.Unreadable(VaultError.Crypto.IntegrityFailure),
                malformed.copyOf() to ItemPlan.Unreadable(VaultError.Crypto.MalformedContainer),
                unreadable.copyOf() to ItemPlan.Unreadable(VaultError.Io(NoSuchElementException("gone"))),
                newer.copyOf() to ItemPlan.Unreadable(VaultError.Crypto.UnsupportedFormatVersion),
            ),
        )

    private fun candidate(id: ByteArray) =
        ExportCandidate(
            id.copyOf(),
            ExportItem("item-${id[0]}", "image/png"),
            100L * id[0],
        )

    private val all = listOf(clean, stored, uncleanable, unverified, malformed, unreadable, newer).map(::candidate)

    private fun ExportSelection.entryFor(id: ByteArray): ExportEntry? = entries.singleOrNull { it.id.contentEquals(id) }

    @Test
    fun `with details removed a cleanable item is cleaned by its plan and the rest that were read leave as stored`() {
        val selection = selectForExport(all, plans, removeDetails = true, exportUncleanable = true)

        assertSame(cleanPlan, selection.entryFor(clean)?.plan)
        assertNull(selection.entryFor(stored)!!.plan)
        assertNull(selection.entryFor(uncleanable)!!.plan)
        assertEquals(0, selection.skipped)
    }

    @Test
    fun `an item that could not be cleaned is skipped unless the user chose to export it as stored`() {
        val selection = selectForExport(all, plans, removeDetails = true, exportUncleanable = false)

        assertNull(selection.entryFor(uncleanable))
        assertEquals(1, selection.skipped)
        assertEquals(2, selection.entries.size)
    }

    @Test
    fun `with details kept every item that was read leaves as stored and none is skipped`() {
        for (exportUncleanable in listOf(true, false)) {
            val selection = selectForExport(all, plans, removeDetails = false, exportUncleanable)

            assertEquals(listOf<ScrubPlan?>(null, null, null), selection.entries.map { it.plan })
            assertEquals(0, selection.skipped)
        }
    }

    @Test
    fun `an item planning could not read is never written and is counted by why`() {
        for (removeDetails in listOf(true, false)) {
            val selection = selectForExport(all, plans, removeDetails, exportUncleanable = true)

            assertNull(selection.entryFor(unverified))
            assertNull(selection.entryFor(malformed))
            assertNull(selection.entryFor(unreadable))
            assertNull(selection.entryFor(newer))
            assertEquals(2, selection.unverified, "a failed check or a damaged container")
            assertEquals(1, selection.unreadable)
            assertEquals(1, selection.needsUpdate, "saved by a newer version of the app")
        }
    }

    @Test
    fun `an item with no plan is not written and is counted as unreadable`() {
        val unplanned = candidate(byteArrayOf(9))
        val selection = selectForExport(listOf(unplanned), plans, removeDetails = true, exportUncleanable = true)

        assertEquals(0, selection.entries.size)
        assertEquals(1, selection.unreadable)
    }

    @Test
    fun `entries keep the selection's order and carry each item's name type and size`() {
        val selection = selectForExport(all, plans, removeDetails = true, exportUncleanable = true)

        assertEquals(listOf("item-1", "item-2", "item-3"), selection.entries.map { it.item.name })
        assertEquals(listOf(100L, 200L, 300L), selection.entries.map { it.size })
        assertEquals(listOf("image/png", "image/png", "image/png"), selection.entries.map { it.item.mime })
    }
}
