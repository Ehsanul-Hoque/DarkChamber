package dev.ehsanfahad.darkchamber.app.share

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import dev.ehsanfahad.darkchamber.app.VaultRootResolver
import dev.ehsanfahad.darkchamber.app.export.ShareDestination
import dev.ehsanfahad.darkchamber.app.nowEpochMillis
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.storage.SharedCopies
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareHandoff
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareKeep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration

/**
 * The app's keeper, over the vault folder's own `shared/` — the area the start-up check and each share's deadline use.
 * A folder that cannot be resolved, or storage that cannot be opened over it, gives a keeper with nothing to keep:
 * sharing is then not offered, and the app still starts.
 */
internal fun sharedCopiesKeeper(
    rootResolver: VaultRootResolver,
    mainContext: CoroutineContext,
    now: () -> Long = ::nowEpochMillis,
    wake: DeletionWake? = null,
    notice: SharedCopiesNotice? = null,
): SharedCopiesKeeper {
    val root = (rootResolver.resolve() as? Outcome.Ok)?.value
    val area = root?.let { runCatching { VaultStorage(it).sharedCopies }.getOrNull() }
    return SharedCopiesKeeper(area, now, mainContext, wake = wake, notice = notice)
}

/** What the countdown shows about the shared copies. Counts nothing and names nothing. */
sealed interface SharedCopiesState {
    /** No copies are kept — none was shared, or all are gone. */
    data object None : SharedCopiesState

    /** Copies are kept until [deadline], in epoch milliseconds. */
    data class Kept(
        val deadline: Long,
    ) : SharedCopiesState

    /**
     * Some copies could not be deleted — by Delete now, at their deadline, or as their share ended; they are tried
     * again later, at the latest when the app next starts.
     */
    data object CouldNotDelete : SharedCopiesState
}

/**
 * The shared copies' keeper, for the life of the app: it outlives the unlocked screens — a share's copies are kept
 * across the lock its pick causes — so it belongs to the root, beside the session gate.
 *
 * It begins each share ([newShare]) and knows which are still waiting for an app to be picked: a lock gives those up
 * ([lock]), since no app will read them. A pick ([handedOver]) keeps a share's copies to its deadline — the later of
 * its own and any earlier share's. While the app runs it deletes them at that deadline itself; when it does not, the
 * platform's scheduled deletion and the start-up check do. [deleteNow] deletes everything at once.
 *
 * [state] is what the countdown shows. Runs on [mainContext]; every call comes from the main thread.
 */
class SharedCopiesKeeper(
    private val area: SharedCopies?,
    private val now: () -> Long,
    mainContext: CoroutineContext,
    private val longest: Duration = ShareKeep.longest,
    // The platform's wake-up for when the app is not running; none where the platform runs nothing in the background.
    private val wake: DeletionWake? = null,
    // The platform's notice outside the app; none where the platform has none.
    private val notice: SharedCopiesNotice? = null,
) {
    private val _state = MutableValue<SharedCopiesState>(SharedCopiesState.None)
    val state: Value<SharedCopiesState> = _state

    private val scope = CoroutineScope(mainContext + SupervisorJob())

    /** The deletion at the deadline, while the app runs. */
    private var atDeadline: Job? = null

    /** Shares begun and not yet handed over or given up, each with its folder's name in the area. */
    private val pending = mutableMapOf<ShareDestination, String>()

    /**
     * Reads the area again, by the start-up rule: copies past their deadline (or with none) are deleted, and copies
     * inside it are kept and shown. Shares still being written or waiting for an app are spared — the deadline is an
     * earlier share's, not theirs. A failure to read leaves the countdown as it was.
     */
    fun refresh() {
        val copies = area ?: return
        val nowMillis = now()
        val latest = nowMillis + longest.inWholeMilliseconds
        when (val kept = copies.deleteIfPast(nowMillis, latest, spare = pending.values.toSet())) {
            is Outcome.Ok -> {
                show(kept.value?.let(SharedCopiesState::Kept) ?: SharedCopiesState.None)
            }

            // Unread before the deadline says nothing about the copies; unread past it, they could not be deleted.
            is Outcome.Err -> {
                val shown = _state.value
                if (shown is SharedCopiesState.Kept && shown.deadline <= nowMillis) {
                    show(SharedCopiesState.CouldNotDelete)
                }
            }
        }
    }

    /**
     * Sharing through the platform's [sheet], or `null` without an area to put copies in — then neither Share nor
     * Open in… is offered.
     */
    internal fun handoff(sheet: ShareSheet): ShareHandoff? = area?.let { KeptShares(this, it, sheet) }

    /**
     * A new share for the export's write to fill, waiting for an app to be picked — or `null` without an area to put its
     * copies in.
     */
    internal fun newShare(): ShareDestination? {
        // Named here, on the main thread, before any copy is written: a deadline reached meanwhile spares it.
        val share = area?.beginShare() ?: return null
        return ShareDestination(share).also { pending[it] = share.id }
    }

    /**
     * [share] was given up — nothing picked, or its writing ended short: its copies go now, and it no longer waits for
     * a lock. Once handed over it keeps its copies.
     */
    internal fun giveUp(share: ShareDestination) {
        pending -= share
        share.discard()
    }

    /**
     * An app was picked for [share]: its copies are now the receiver's to read, kept for [keepFor] from now — or until
     * an earlier share's deadline, if that is later; a deadline further out than any share keeps (the clock set back)
     * is not believed, so it extends nothing. `false`, and nothing kept, when the share was already given up (a pick
     * that came after a lock).
     */
    internal fun handedOver(
        share: ShareDestination,
        keepFor: Duration,
    ): Boolean {
        pending -= share
        val copies = area
        if (copies == null || !share.handOver()) return false
        val nowMillis = now()
        // An earlier deadline already past loses to this one in the max; only one too far out needs refusing.
        val earlier = copies.deadline()?.takeIf { it <= nowMillis + longest.inWholeMilliseconds }
        val deadline = maxOf(earlier ?: 0L, nowMillis + keepFor.inWholeMilliseconds)
        // A deadline that will not write leaves the copies to the start-up check, which deletes copies with none: the
        // backstop errs towards deleting early, never towards keeping them.
        copies.setDeadline(deadline)
        show(SharedCopiesState.Kept(deadline))
        return true
    }

    /**
     * [share] is over though it was handed over — its platform's sheet has closed and keeps nothing after (iOS) — so
     * its copies go now. With none left at all, the deadline goes too and nothing is shown; an earlier share's copies
     * keep theirs.
     */
    internal fun released(share: ShareDestination) {
        pending -= share
        share.release()
        val copies = area ?: return
        if ((copies.list() as? Outcome.Ok)?.value?.isEmpty() == true) {
            show(if (copies.deleteAll() is Outcome.Ok) SharedCopiesState.None else SharedCopiesState.CouldNotDelete)
        }
    }

    /** The vault locked: every share still waiting for an app is given up. Shares handed over keep their copies. */
    fun lock() = giveUpPending()

    /** Delete every copy now, and any share still being prepared with them. */
    fun deleteNow() {
        giveUpPending()
        val copies = area ?: return
        show(if (copies.deleteAll() is Outcome.Ok) SharedCopiesState.None else SharedCopiesState.CouldNotDelete)
    }

    /** Stops the deletion at the deadline; the platform's and the start-up check's still stand. */
    fun close() = scope.cancel()

    private fun giveUpPending() {
        pending.keys.forEach { it.discard() }
        pending.clear()
    }

    /**
     * Shows [state] and, while copies are kept, waits to delete them at their deadline — and has the platform wake the
     * app for it, should the app not be running then. Copies gone, no wake; copies that could not be deleted keep the
     * wake they had — one still to come tries them again, and the next start does in any case. The platform's notice
     * shows the same, outside the app.
     */
    private fun show(state: SharedCopiesState) {
        _state.value = state
        notice?.show(state)
        when (state) {
            is SharedCopiesState.Kept -> wake?.set(state.deadline)
            SharedCopiesState.None -> wake?.cancel()
            SharedCopiesState.CouldNotDelete -> Unit
        }
        atDeadline?.cancel()
        atDeadline =
            (state as? SharedCopiesState.Kept)?.let { kept ->
                scope.launch {
                    delay((kept.deadline - now()).coerceAtLeast(0))
                    refresh()
                }
            }
    }
}
