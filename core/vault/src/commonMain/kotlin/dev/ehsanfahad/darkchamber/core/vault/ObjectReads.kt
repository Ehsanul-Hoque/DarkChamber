package dev.ehsanfahad.darkchamber.core.vault

import dev.ehsanfahad.darkchamber.core.crypto.DchmCodec
import dev.ehsanfahad.darkchamber.core.crypto.VaultSession
import dev.ehsanfahad.darkchamber.core.db.CatalogStore
import dev.ehsanfahad.darkchamber.core.db.Items
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.model.flatMap
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import kotlinx.io.RawSink

/**
 * The read paths over a vault object's bytes — the whole file into a sink, or any range by position — kept apart
 * from [VaultObjects]' imports, albums and listings, which delegate here. What each one does and answers is
 * documented on [VaultObjects], the public surface.
 */
internal class ObjectReads(
    private val session: VaultSession,
    private val storage: VaultStorage,
    private val catalog: CatalogStore,
    private val codec: DchmCodec,
) {
    /**
     * [VaultObjects.openObject]. The stored bytes are read through a [SessionGuardedSource], so a lock — or
     * [stillWanted] answering `false` — stops the decrypt at the codec's next refill — inside the chunk it is
     * reading, before that chunk's plaintext is released — rather than after the rest of the file; the raw key is
     * zeroed by [VaultSession.useDek] either way.
     */
    fun openObject(
        id: ByteArray,
        sink: RawSink,
        stillWanted: () -> Boolean,
    ): Outcome<Unit> =
        catalog.itemRow(id).flatMap { row ->
            try {
                // Triple-nested: useDek(readObject(decryptContainer)); each layer wraps in an Outcome.
                // flatMap { it } collapses one level of nesting, keeping the innermost precise error.
                session
                    .useDek(row.dek_wrapped) { rawDek ->
                        storage.readObject(id) { src ->
                            val guarded = SessionGuardedSource(src) { session.isOpen && stillWanted() }
                            codec.decryptContainer(rawDek, id, guarded, sink)
                        }
                    }.flatMap { it }
                    .flatMap { it }
                    .stoppedNamed()
            } catch (_: IllegalStateException) {
                // A closed session refuses the key by throwing; that is a stop, and nothing may throw from here.
                Outcome.Err(VaultError.Stopped)
            }
        }

    /** [VaultObjects.openRange]. */
    fun openRange(id: ByteArray): Outcome<RangeReader> =
        catalog.itemRow(id).flatMap { row -> openRangeOver(id, row.dek_wrapped, stillWanted = { session.isOpen }) }

    /** [VaultObjects.openRangeOver]. */
    fun openRangeOver(
        id: ByteArray,
        dekWrapped: ByteArray,
        stillWanted: () -> Boolean,
    ): Outcome<RangeReader> =
        storage.openObjectReader(id).flatMap { file ->
            ChunkRangeReader.open(session, codec, file, id, dekWrapped, stillWanted)
        }
}

/** The catalog row for object [id], or [absentObject] when there is none; a catalog failure as it came. */
internal fun CatalogStore.itemRow(id: ByteArray): Outcome<Items> =
    getItem(id).flatMap { row -> if (row == null) absentObject(id) else Outcome.Ok(row) }

/** What an unknown object id answers: `VaultError.Io(NoSuchElementException)`, naming only the id's length. */
internal fun absentObject(id: ByteArray): Outcome.Err =
    Outcome.Err(VaultError.Io(NoSuchElementException("no vault object for id (${id.size} bytes)")))
