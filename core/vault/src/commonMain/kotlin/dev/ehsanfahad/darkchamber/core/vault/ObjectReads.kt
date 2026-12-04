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
    /** [VaultObjects.openObject]. */
    fun openObject(
        id: ByteArray,
        sink: RawSink,
    ): Outcome<Unit> =
        catalog.itemRow(id).flatMap { row ->
            // Triple-nested: useDek(readObject(decryptContainer)); each layer wraps in an Outcome.
            // flatMap { it } collapses one level of nesting, keeping the innermost precise error.
            session
                .useDek(row.dek_wrapped) { rawDek ->
                    storage.readObject(id) { src -> codec.decryptContainer(rawDek, id, src, sink) }
                }.flatMap { it }
                .flatMap { it }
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
