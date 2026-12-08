package dev.ehsanfahad.darkchamber.feature.vault.domain

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.scrub.CouldNotCleanReason
import dev.ehsanfahad.darkchamber.core.scrub.ScrubAnswer
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory
import dev.ehsanfahad.darkchamber.core.scrub.ScrubPlan
import dev.ehsanfahad.darkchamber.core.scrub.ScrubSource
import dev.ehsanfahad.darkchamber.core.scrub.Scrubber
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/** An item's bytes as the scrubber reads them, held open until closed. */
internal interface PlanSource :
    ScrubSource,
    AutoCloseable

/** What planning found for one item. */
internal sealed interface ItemPlan {
    /** It can be cleaned by [plan]. */
    class Clean(
        val plan: ScrubPlan,
    ) : ItemPlan

    /** Not a format the scrubber cleans: it can only leave as stored. */
    data object AsStored : ItemPlan

    /** A format the scrubber cleans, but this file could not be planned. */
    data class CouldNotClean(
        val reason: CouldNotCleanReason,
    ) : ItemPlan

    /** The item could not be read to plan it. */
    data class Unreadable(
        val error: VaultError,
    ) : ItemPlan
}

/**
 * Every selected item's plan, and what they add up to — the dialog's "Found" list and its counts, and
 * the plan the write reuses for each item. Byte ranges, categories and reasons only: no content.
 *
 * Kept by the id's hex, never by the array: ids arrive decoded afresh, and two arrays holding one id
 * are different keys to a map.
 */
internal class ExportPlans(
    plans: List<Pair<ByteArray, ItemPlan>>,
) {
    private val byId: Map<String, ItemPlan> = plans.associate { (id, plan) -> id.toHexString() to plan }

    /** Every kind of detail any item's plan removes. */
    val categories: Set<ScrubCategory> =
        byId.values.filterIsInstance<ItemPlan.Clean>().flatMapTo(mutableSetOf()) { it.plan.categories }

    val cleanable: Int = byId.values.count { it is ItemPlan.Clean }
    val asStored: Int = byId.values.count { it is ItemPlan.AsStored }
    val couldNotClean: Int = byId.values.count { it is ItemPlan.CouldNotClean }
    val unreadable: Int = byId.values.count { it is ItemPlan.Unreadable }

    /** The plan made for the item [id], or `null` for an item that was not planned. */
    fun planFor(id: ByteArray): ItemPlan? = byId[id.toHexString()]
}

/**
 * Plans an export: every item, in order, through [openSource] — the item's range reader, which reads
 * only what each plan needs (an MP4's metadata may sit at its end) — and closes each reader once its
 * plan is made. Runs on [ioContext]: a plan decrypts chunks.
 */
internal class PlanExport(
    private val openSource: (id: ByteArray, stillWanted: () -> Boolean) -> Outcome<PlanSource>,
    private val ioContext: CoroutineContext,
) {
    /**
     * Plans [ids] and reports "[planned] of [total]" after each one.
     *
     * A lock — the vault answering [VaultError.Stopped] to an open or a read — ends planning with
     * that error and no plans: a dialog must not offer an export from a vault that is gone. Cancelling
     * the calling job stops it too, at the next read (each read asks whether the job is still active),
     * and the job ends cancelled. Either way every reader opened is closed and nothing is kept.
     */
    suspend operator fun invoke(
        ids: List<ByteArray>,
        onProgress: (planned: Int, total: Int) -> Unit = { _, _ -> },
    ): Outcome<ExportPlans> =
        withContext(ioContext) {
            val job = coroutineContext[Job]
            val stillWanted = { job?.isActive != false }
            val plans = mutableListOf<Pair<ByteArray, ItemPlan>>()
            for ((index, id) in ids.withIndex()) {
                ensureActive()
                val plan = planOne(id, stillWanted)
                if (plan is ItemPlan.Unreadable &&
                    plan.error == VaultError.Stopped
                ) {
                    return@withContext Outcome.Err(VaultError.Stopped)
                }
                plans += id to plan
                onProgress(index + 1, ids.size)
            }
            Outcome.Ok(ExportPlans(plans))
        }

    private fun planOne(
        id: ByteArray,
        stillWanted: () -> Boolean,
    ): ItemPlan =
        when (val opened = openSource(id, stillWanted)) {
            is Outcome.Err -> {
                ItemPlan.Unreadable(opened.error)
            }

            is Outcome.Ok -> {
                opened.value.use { source ->
                    when (val answer = Scrubber.plan(source)) {
                        is Outcome.Err -> ItemPlan.Unreadable(answer.error)
                        is Outcome.Ok -> answer.value.toItemPlan()
                    }
                }
            }
        }
}

private fun ScrubAnswer.toItemPlan(): ItemPlan =
    when (this) {
        is ScrubAnswer.Cleanable -> ItemPlan.Clean(plan)
        ScrubAnswer.NotCleaned -> ItemPlan.AsStored
        is ScrubAnswer.CouldNotClean -> ItemPlan.CouldNotClean(reason)
    }
