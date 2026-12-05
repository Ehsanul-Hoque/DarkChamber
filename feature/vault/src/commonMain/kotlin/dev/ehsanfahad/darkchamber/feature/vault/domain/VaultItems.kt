package dev.ehsanfahad.darkchamber.feature.vault.domain

import dev.ehsanfahad.darkchamber.core.model.ItemFilter
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.vault.AlbumSummary
import dev.ehsanfahad.darkchamber.core.vault.AssignSummary
import dev.ehsanfahad.darkchamber.core.vault.ImportPhase
import dev.ehsanfahad.darkchamber.core.vault.RangeReader
import dev.ehsanfahad.darkchamber.core.vault.VaultItemSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.io.RawSink
import kotlinx.io.RawSource

/**
 * The feature's view of the vault — the repository interface the use cases depend on
 * (docs/engineering/MODULES.md §3: `presentation → domain ← data`).
 *
 * It exists so the use cases can be tested without standing up a session, a keystore, a codec, real
 * storage and a catalog. The one production implementation adapts `core:vault`'s `VaultObjects`,
 * which stays the feature's *only* route to vault data: no cipher primitive, no filesystem API and
 * no SQLDelight type is reachable from this module.
 */
internal interface VaultItems {
    /**
     * The live listing, re-emitting on every catalog change. [filter] chooses what it covers — the
     * whole vault, one album, or the items in no album.
     *
     * The three cases are a filter, not a destination: unlike an album id being *assigned*, where
     * `null` means "unfile these", there is no value of a nullable id that means "the unfiled ones"
     * — which is why this is a type and not a parameter that can be left out.
     */
    fun observe(filter: ItemFilter): Flow<List<VaultItemSummary>>

    /**
     * The live album listing, re-emitting whenever the catalog changes — **including when only the
     * items change**, which is what keeps a count and a cover current while every album row stays
     * byte-identical.
     *
     * One small decrypt per album and nothing per item, which is the property that makes the album
     * grid affordable in a large vault.
     */
    fun observeAlbums(): Flow<List<AlbumSummary>>

    /**
     * Create an album named [name], returning its new id.
     *
     * **[name] must already be usable** — non-blank, and whatever else the surface decided a name
     * has to be. The vault treats a blank one as a caller bug and throws, deliberately: deciding
     * what to do about what the user typed belongs to the layer that can say so on screen, which is
     * why [CreateAlbum] exists rather than this being called from a component.
     *
     * Duplicate names are allowed — the id is identity and the name is a label — so this never fails
     * for a name that is already taken.
     */
    fun createAlbum(name: String): Outcome<ByteArray>

    /**
     * Rename the album with [id]. Same contract as [createAlbum] for [name]: already usable, or the
     * vault throws. An album that is not there is a failure rather than a create.
     */
    fun renameAlbum(
        id: ByteArray,
        name: String,
    ): Outcome<Unit>

    /**
     * Delete the album with [id]. **Its items are kept** — they become unfiled, and nothing of theirs
     * is touched: an album is a label on an item, not a container that owns it.
     *
     * Not idempotent-but-silent: an id that is not there succeeds, because the user's intent is
     * already true and nothing was falsely reported as destroyed.
     */
    fun deleteAlbum(id: ByteArray): Outcome<Unit>

    /**
     * File every id in [ids] into [albumId], or unfile them all when it is `null`.
     *
     * **A move, not a copy.** An item is in at most one album, so filing something already filed takes
     * it out of where it was — there is no second copy of anything, encrypted or otherwise.
     *
     * One write for the whole set, which is why this is not a loop over a single-item call: every
     * listing re-emits on any write to the items table and re-decrypts each row's metadata, so fifty
     * separate writes would mean fifty re-decrypts of a list being looked at.
     *
     * The summary matters because ids can go missing between selecting and moving — an item shredded
     * in between is an ordinary race, skipped rather than failed — and a caller that cannot see the
     * difference can only report a half-move as a clean one.
     */
    fun assignItems(
        ids: List<ByteArray>,
        albumId: ByteArray?,
    ): Outcome<AssignSummary>

    /**
     * Stream-encrypt a payload into the vault, returning the new object's id.
     *
     * [onProgress] receives the phase the import is in and the bytes read so far within it. The
     * encrypt phase runs to `2 × size` because the container reads its payload twice; the other
     * phases divide by something else, or by nothing at all. Turning any of that into something a
     * user sees is the caller's job — `core:vault` owns no total and no percentage, and the phase is
     * there because which denominator applies is the one part only it can know.
     *
     * [isActive] going false aborts within a read rather than at the end of the file: the encrypt is
     * blocking, so a caller that waited for the loop to notice would wait out the rest of a video.
     *
     * [albumId] files the item as it is created, so importing into the album being viewed does not
     * need a second step. `null` leaves it unfiled, which is what an import from the whole-vault
     * view does. An album that is not there fails the import rather than quietly unfiling it.
     *
     * [first] is an already-open source over the same payload, standing in for the first open the
     * vault would otherwise perform. It is how a caller keeps a provider's blocking open somewhere it
     * can be abandoned: the vault is synchronous, so a wait inside it cannot be given up on.
     * **Ownership passes with it** — the vault closes it on every path, so a caller must not. `null`
     * leaves the vault to open the payload itself, which is right for a caller with nothing to
     * abandon.
     */
    fun import(
        name: String,
        mime: String,
        albumId: ByteArray? = null,
        onProgress: (ImportPhase, Long) -> Unit = { _, _ -> },
        isActive: () -> Boolean = { true },
        first: RawSource? = null,
        openSource: () -> RawSource,
    ): Outcome<ByteArray>

    /**
     * The stored preview for [id], decrypted into memory — or `Ok(null)` when the item has none,
     * which is the ordinary state for every non-image and everything imported before previews
     * existed.
     *
     * Absence is **not** an error, and an error is not absence: a preview whose bytes fail their
     * integrity tag comes back as `Err`, because that is a tampering signal and drawing the same
     * fallback badge an unsupported type gets would hide it.
     */
    fun thumbnail(id: ByteArray): Outcome<ByteArray?>

    /**
     * Decrypt the object [id] into [sink], blocking, in bounded RAM on the vault's side.
     *
     * **The sink sees plaintext before the whole object is verified.** Each chunk is released as soon
     * as *that chunk's* tag checks out, and the whole-plaintext digest is compared only at the end. So
     * what reached the sink means nothing until this returns `Ok`: on `Err` it may hold the first part
     * of a tampered or truncated object, and must be dropped, never drawn.
     *
     * A lock, or [stillWanted] answering `false`, stops the read within a chunk and answers
     * `VaultError.Stopped`.
     */
    fun open(
        id: ByteArray,
        sink: RawSink,
        stillWanted: () -> Boolean = { true },
    ): Outcome<Unit>

    /**
     * Open the object [id] for reads of any byte range, decrypting only the chunks a read touches — what
     * a player streams from. Opening checks the container's prelude, header, last chunk and exact
     * length, so a damaged or truncated object fails here. **The caller owns the reader** and closes it.
     *
     * Every chunk read is authenticated; the whole-plaintext digest is not, since a range read never
     * reads the whole object. A reader also refuses once the session locks.
     */
    fun openRange(id: ByteArray): Outcome<RangeReader>

    /**
     * Crypto-shred the item [id]: its catalog row goes first — the row holds its only wrapped key, so
     * the item is unreadable the moment that commits — then its files, best effort. `Ok` once the row
     * is gone; `Err` means nothing was deleted, including for an id that is no longer there.
     */
    fun shred(id: ByteArray): Outcome<Unit>

    /**
     * Crypto-shred every item in [ids] at once: the rows go together in one catalog transaction, so a
     * failure leaves every item intact, and the listings re-read once. `Ok` carries how many were
     * shredded — an id already gone is skipped, not counted; `Err` means nothing was deleted.
     */
    fun shredMany(ids: List<ByteArray>): Outcome<Long>
}
