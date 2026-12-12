package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.model.flatMap
import dev.ehsanfahad.darkchamber.core.storage.SharedCopy
import dev.ehsanfahad.darkchamber.core.storage.SharedShare
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportFile
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndUpdate
import kotlin.concurrent.atomics.update

/**
 * Where one share's copies are written — a Share or an Open in…: the vault's shared copies' area, one copy per
 * file under the item's own name, so the receiving app shows what the user knows it as.
 *
 * A share is **pending** while it is written and until an app is picked, then either **handed over** ([handOver])
 * — its copies now the receiver's to read until their deadline — or **discarded** ([discard]): nothing was picked,
 * or the vault locked first, so no app has them and they go at once. Whichever comes first wins; the other is then
 * refused — except [release], which ends a share handed over where the platform keeps nothing after its share sheet
 * closes. The writer runs off the main thread while a lock or the chooser's answer arrives on it, so the state changes
 * in one atomic step each.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class ShareDestination(
    // How a copy is made — the area's own create; a parameter only so a test can land a lock in the middle of one.
    private val createCopy: (name: String) -> Outcome<SharedCopy>,
) : ExportDestination {
    constructor(share: SharedShare) : this(share::create)

    private val state = AtomicReference<State>(State.Pending(emptyList()))

    /**
     * Creates [item]'s copy in a folder of its own. The name is the stored one made safe ([shareFileName]); two
     * items with one name each keep it. A share no longer pending takes no copy: `Err(Stopped)`, nothing left behind
     * — including a copy whose create raced a lock, which deletes itself.
     */
    override fun create(item: ExportItem): Outcome<ExportFile> =
        createCopy(shareFileName(item.name)).flatMap { copy -> opened(ShareCopy(copy, item.mime)) }

    /** [entry]'s copy opened for writing and joined to the share — or deleted again, and the reason answered. */
    @Suppress("TooGenericExceptionCaught") // Opening the copy throws what the platform likes; every failure is an Err.
    private fun opened(entry: ShareCopy): Outcome<ExportFile> {
        val copy = entry.copy
        val sink =
            try {
                copy.sink()
            } catch (e: Exception) {
                copy.delete()
                return Outcome.Err(exportFailure(e))
            }
        val file =
            OpenedExportFile(sink) {
                state.update { if (it is State.Pending) State.Pending(it.copies - entry) else it }
                copy.delete() is Outcome.Ok
            }
        // Joined to the share in one step: a discard either comes after and deletes this copy with the rest, or came
        // first, and the copy deletes itself here.
        val before = state.fetchAndUpdate { if (it is State.Pending) State.Pending(it.copies + entry) else it }
        return if (before is State.Pending) {
            Outcome.Ok(file)
        } else {
            file.delete()
            Outcome.Err(VaultError.Stopped)
        }
    }

    override fun failureOf(error: Throwable): VaultError = exportFailure(error)

    /** The writing is over; the copies stay for the hand-off, which decides when they go. */
    override fun close() = Unit

    /** This share's copies, in the order written — every file created and not deleted since; none once discarded. */
    fun copies(): List<ShareCopy> =
        when (val now = state.load()) {
            is State.Pending -> now.copies
            is State.HandedOver -> now.copies
            State.Discarded -> emptyList()
        }

    /**
     * An app was picked: the copies are now the receiver's, kept to their deadline. Answers `false` when the share
     * was already discarded — a pick that came after a lock — and then nothing is handed over.
     */
    fun handOver(): Boolean {
        val before = state.fetchAndUpdate { if (it is State.Pending) State.HandedOver(it.copies) else it }
        return before is State.Pending
    }

    /**
     * No app has the copies — nothing was picked, or the vault locked before a pick — so they are deleted now. A share
     * already handed over is left alone: its receiver may still be reading. Best effort: a copy that will not delete
     * is left to the deadline and the start-up check.
     */
    fun discard() {
        val before = state.fetchAndUpdate { if (it is State.HandedOver) it else State.Discarded }
        if (before is State.Pending) before.copies.forEach { it.copy.delete() }
    }

    /**
     * The share is over — where the platform keeps no copies after its share sheet closes (iOS) — so its copies are
     * deleted now, handed over or not. Best effort, like [discard].
     */
    fun release() {
        when (val before = state.exchange(State.Discarded)) {
            is State.Pending -> before.copies.forEach { it.copy.delete() }
            is State.HandedOver -> before.copies.forEach { it.copy.delete() }
            State.Discarded -> Unit
        }
    }

    private sealed interface State {
        class Pending(
            val copies: List<ShareCopy>,
        ) : State

        class HandedOver(
            val copies: List<ShareCopy>,
        ) : State

        data object Discarded : State
    }
}

/** One copy of a share, with the type the hand-off tells the receiving app. Its path names the item: never logged. */
internal class ShareCopy(
    val copy: SharedCopy,
    val mime: String,
) {
    override fun toString(): String = "ShareCopy(mime=$mime)"
}

/**
 * The name a shared copy takes: the stored name, as Save to… writes it into a folder ([exportFileName]) — and a
 * backslash becomes "_" as well, since the shared area takes no name that some reader could split into folders.
 */
internal fun shareFileName(name: String): String = exportFileName(name, 0).replace('\\', '_')
