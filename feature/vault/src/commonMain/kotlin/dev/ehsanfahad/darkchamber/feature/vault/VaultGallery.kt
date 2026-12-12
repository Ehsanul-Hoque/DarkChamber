package dev.ehsanfahad.darkchamber.feature.vault

import coil3.ImageLoader
import coil3.PlatformContext
import com.arkivanov.decompose.ComponentContext
import dev.ehsanfahad.darkchamber.core.model.ItemFilter
import dev.ehsanfahad.darkchamber.core.model.NotSavedReporter
import dev.ehsanfahad.darkchamber.core.model.map
import dev.ehsanfahad.darkchamber.core.vault.VaultObjects
import dev.ehsanfahad.darkchamber.feature.vault.api.AlbumTileName
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.FilePicker
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryOrder
import dev.ehsanfahad.darkchamber.feature.vault.api.LinkOpener
import dev.ehsanfahad.darkchamber.feature.vault.api.PhotoPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenDisplay
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareHandoff
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultAlbumsComponent
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultGalleryComponent
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultImports
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPdfRenderer
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPlayerFactory
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultViewerComponent
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerImageDecoder
import dev.ehsanfahad.darkchamber.feature.vault.data.RangeReaderPlanSource
import dev.ehsanfahad.darkchamber.feature.vault.data.VaultObjectsItems
import dev.ehsanfahad.darkchamber.feature.vault.domain.CreateAlbum
import dev.ehsanfahad.darkchamber.feature.vault.domain.DeleteAlbum
import dev.ehsanfahad.darkchamber.feature.vault.domain.FileItems
import dev.ehsanfahad.darkchamber.feature.vault.domain.GalleryControls
import dev.ehsanfahad.darkchamber.feature.vault.domain.ImportCoordinator
import dev.ehsanfahad.darkchamber.feature.vault.domain.ImportFile
import dev.ehsanfahad.darkchamber.feature.vault.domain.ImportQueue
import dev.ehsanfahad.darkchamber.feature.vault.domain.ObserveAlbum
import dev.ehsanfahad.darkchamber.feature.vault.domain.ObserveAlbums
import dev.ehsanfahad.darkchamber.feature.vault.domain.ObserveGallery
import dev.ehsanfahad.darkchamber.feature.vault.domain.PlanExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.RenameAlbum
import dev.ehsanfahad.darkchamber.feature.vault.domain.ShredItem
import dev.ehsanfahad.darkchamber.feature.vault.domain.ShredItems
import dev.ehsanfahad.darkchamber.feature.vault.domain.WriteExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.WriteShare
import dev.ehsanfahad.darkchamber.feature.vault.presentation.DefaultVaultAlbumsComponent
import dev.ehsanfahad.darkchamber.feature.vault.presentation.DefaultVaultGalleryComponent
import dev.ehsanfahad.darkchamber.feature.vault.presentation.DefaultVaultViewerComponent
import dev.ehsanfahad.darkchamber.feature.vault.presentation.ExportTools
import dev.ehsanfahad.darkchamber.feature.vault.presentation.LoadViewerImage
import dev.ehsanfahad.darkchamber.feature.vault.presentation.ShareTools
import dev.ehsanfahad.darkchamber.feature.vault.presentation.vaultImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.CoroutineContext

/**
 * Build the import batch for one unlocked session. The feature's other construction surface, kept
 * separate from the gallery's on purpose: **a batch outlives any screen**, so it cannot be created
 * by one.
 *
 * [scope] must be the session's own feature scope — cancelling it is what makes a lock stop an
 * import, and nothing else should be able to.
 */
fun vaultImports(
    vaultObjects: VaultObjects,
    photoPicker: PhotoPicker,
    filePicker: FilePicker,
    scope: CoroutineScope,
    // Where the encrypt runs. Off the caller's thread in production — the whole payload passes
    // through AES-GCM — and injected so host tests can drive a batch to completion deterministically.
    ioContext: CoroutineContext = Dispatchers.Default,
): VaultImports {
    val items = VaultObjectsItems(vaultObjects)
    return ImportCoordinator(
        photoPicker = photoPicker,
        filePicker = filePicker,
        queue =
            ImportQueue(
                importFile = ImportFile(vault = items, ioContext = ioContext),
                // The same context: reading a picked file's details is a provider round-trip, so it
                // belongs wherever the encrypt already runs rather than on the thread driving the batch.
                ioContext = ioContext,
            ),
        scope = scope,
        // The same reason as the encrypt: deleting an original is a blocking provider call, and a
        // batch of them on the UI thread is a frozen app.
        ioContext = ioContext,
    )
}

/**
 * Build the gallery component. The feature's whole screen-construction surface: use cases, the
 * repository adapter and the component implementation all stay `internal` behind it.
 *
 * [vaultObjects] must come from the **session scope** — it holds the live `VaultSession`, so the
 * component cannot outlive the unlocked subtree that owns it. [imports] likewise, and for a stronger
 * reason: the component only watches and steers the batch, it does not own it.
 *
 * This is a plain factory rather than a Koin module of its own (docs/engineering/PATTERNS.md §1
 * describes the latter): the feature's dependencies are session-scoped, and the app module owns that
 * scope. A Koin module here would either have to hardcode the app's scope qualifier or resolve from
 * the root graph, where a live session must never be registered.
 */
fun vaultGalleryComponent(
    componentContext: ComponentContext,
    vaultObjects: VaultObjects,
    imports: VaultImports,
    mainContext: CoroutineContext = Dispatchers.Main,
    // Where an album rename or delete runs. Small writes, but blocking ones, and the thread they must
    // not run on is the one drawing the screen they change.
    ioContext: CoroutineContext = Dispatchers.Default,
    // What this instance of the gallery lists: the whole vault, one album, or the unfiled items.
    // A construction parameter rather than an intent, because it is the screen's identity — the
    // host pushes a new child to change it, and nothing on screen can.
    filter: ItemFilter = ItemFilter.All,
    // What the screen that opened this one already knew the album was called — the album grid reports
    // it beside the id it opens. The screen starts from it so its name is on the bar in the first
    // frame, and the album listing replaces it from its first emission onwards. Held in memory only,
    // like every other decrypted name: the host must not route it through a navigation config.
    openedAlbumName: AlbumTileName? = null,
    // Where leaving an album goes: a successful delete, or the notice shown when the album disappeared
    // from somewhere else. Unused by the other two listings, which have no album to leave.
    onLeaveAlbum: () -> Unit = {},
    // Where the camera button goes. The host opens the camera with this listing's filter as its
    // destination; this component never learns that a camera exists.
    onOpenCamera: () -> Unit = {},
    // Where a tap on a tile goes outside selecting: the viewer, on this listing, with the order and
    // the search the grid is showing. The query is part of a file name the user typed — hand it on in
    // memory, never through a navigation config.
    onOpenItem: (id: ByteArray, order: GalleryOrder, query: String) -> Unit = { _, _, _ -> },
    // The platform's place picker and the record a lock's losses are reported to. Both or no export: an export
    // a lock stopped and nobody was told of would leave a half-written file unexplained.
    exportPicker: ExportPicker? = null,
    notSaved: NotSavedReporter? = null,
    // The screen's controls: an export keeps the screen on while it writes, since a screen that sleeps locks the
    // vault and stops it. Without them the screen sleeps on the phone's own timer.
    display: ScreenDisplay? = null,
    // The platform's hand-off to other apps and the session's own lock, which follows a pick. Both, with an export,
    // or no Share and no Open in…: copies handed over without the lock would leave the vault open beside the app.
    shareHandoff: ShareHandoff? = null,
    lockVault: (() -> Unit)? = null,
): VaultGalleryComponent {
    val items = VaultObjectsItems(vaultObjects)
    return DefaultVaultGalleryComponent(
        componentContext = componentContext,
        observeGallery = ObserveGallery(items),
        imports = imports,
        observeAlbum = ObserveAlbum(items),
        renameAlbum = RenameAlbum(vault = items, ioContext = ioContext),
        deleteAlbum = DeleteAlbum(vault = items, ioContext = ioContext),
        observeAlbums = ObserveAlbums(items),
        createAlbum = CreateAlbum(vault = items, ioContext = ioContext),
        fileItems = FileItems(vault = items, ioContext = ioContext),
        shredItems = ShredItems(vault = items, ioContext = ioContext)::invoke,
        mainContext = mainContext,
        filter = filter,
        openedAlbumName = openedAlbumName,
        onLeaveAlbum = onLeaveAlbum,
        onOpenCamera = onOpenCamera,
        onOpenItem = onOpenItem,
        exportTools = exportTools(items, exportPicker, notSaved, ioContext, shareHandoff, lockVault),
        display = display,
    )
}

/**
 * What an export needs, or `null` without a picker or a record. The check reads each item through its range reader
 * (only what a plan needs), stopping when the caller stops; the write reads each whole, verified, and reports a lock's
 * losses to [notSaved]. Both read on [ioContext]. Share and Open in… come with [handoff] and [lockVault] together.
 */
private fun exportTools(
    items: VaultObjectsItems,
    picker: ExportPicker?,
    notSaved: NotSavedReporter?,
    ioContext: CoroutineContext,
    handoff: ShareHandoff?,
    lockVault: (() -> Unit)?,
): ExportTools? {
    if (picker == null || notSaved == null) return null
    val sharing =
        if (handoff != null && lockVault != null) {
            ShareTools(
                handoff = handoff,
                write = WriteShare(items = items, notSaved = notSaved, ioContext = ioContext),
                lockVault = lockVault,
            )
        } else {
            null
        }
    return ExportTools(
        plan =
            PlanExport(
                openSource = { id, stillWanted -> items.openRange(id).map { RangeReaderPlanSource(it, stillWanted) } },
                ioContext = ioContext,
            ),
        write = WriteExport(items = items, notSaved = notSaved, ioContext = ioContext),
        picker = picker,
        sharing = sharing,
    )
}

/**
 * Build the album grid component. Same rules as the gallery's factory: [vaultObjects] must come from
 * the session scope, and everything behind this stays `internal`.
 *
 * The screen it feeds draws album names and counts, which is why it belongs inside the unlocked
 * subtree like every other decrypted-content screen.
 */
fun vaultAlbumsComponent(
    componentContext: ComponentContext,
    vaultObjects: VaultObjects,
    mainContext: CoroutineContext = Dispatchers.Main,
    // Where a create runs: it seals a name and writes a catalog row, which is small but blocking, and
    // the thread it must not run on is the one drawing the grid it will change.
    ioContext: CoroutineContext = Dispatchers.Default,
    // Reports the tapped album's name beside its id, for the screen being opened to start from —
    // null when the grid is not listing that id. See `vaultGalleryComponent`'s `openedAlbumName`.
    onOpenAlbum: (ByteArray, AlbumTileName?) -> Unit,
    onOpenUnfiled: () -> Unit,
): VaultAlbumsComponent {
    val items = VaultObjectsItems(vaultObjects)
    return DefaultVaultAlbumsComponent(
        componentContext = componentContext,
        observeAlbums = ObserveAlbums(items),
        createAlbum = CreateAlbum(vault = items, ioContext = ioContext),
        mainContext = mainContext,
        onOpenAlbum = onOpenAlbum,
        onOpenUnfiled = onOpenUnfiled,
    )
}

/**
 * Build the viewer: one item at a time, swiping through the listing it was opened from. Same rules as
 * the gallery's factory — [vaultObjects] must come from the session scope, and everything behind this
 * stays `internal`.
 *
 * [filter] and [startId] are ids, and may come from a navigation config. [order] and [query] are what
 * the grid was showing at the tap: [query] is part of a file name the user typed, so the host hands
 * both over in memory and never through a config — absent, the viewer shows newest first, unsearched.
 */
fun vaultViewerComponent(
    componentContext: ComponentContext,
    vaultObjects: VaultObjects,
    decoder: ViewerImageDecoder,
    filter: ItemFilter,
    startId: ByteArray,
    order: GalleryOrder = GalleryOrder.Newest,
    query: String = "",
    // Leaving, with the id of the item last shown, so the grid can bring it into view.
    onBack: (lastViewedId: ByteArray) -> Unit,
    // The platform's player. Without one, a video or audio page shows its badge, as before playback.
    players: VaultPlayerFactory? = null,
    // The screen's brightness, orientation and sleep for a player page, and the screen kept on while an
    // export writes. Without it a video page has no orientation button and no brightness slide.
    display: ScreenDisplay? = null,
    // The platform's PDF renderer. Without one, a PDF page shows its badge, as before PDFs.
    pdfs: VaultPdfRenderer? = null,
    // The platform's browser hand-off and the session's own lock, which the viewer calls once a
    // browser has taken an address. Both or no link opens: a link that left without the lock would
    // leave the vault open beside the browser.
    links: LinkOpener? = null,
    lockVault: (() -> Unit)? = null,
    mainContext: CoroutineContext = Dispatchers.Main,
    // Where a page is read, decrypted and decoded, and where a delete runs: all blocking, all large
    // or slow, none of it for the thread drawing the pager.
    ioContext: CoroutineContext = Dispatchers.Default,
    // Where a player is let go. Never the main thread: a decoder can block for seconds as it shuts
    // down, and a lock must not wait for it.
    releaseContext: CoroutineContext = Dispatchers.Default,
    // Where every call to an open PDF runs — open, page sizes, drawing, close — one at a time: the
    // renderer is not safe from two at once. One for this viewer; injected so a test can hold it.
    pdfContext: CoroutineContext = Dispatchers.Default.limitedParallelism(1),
    // The platform's place picker and the record a lock's losses are reported to: both or no export, as the
    // gallery's.
    exportPicker: ExportPicker? = null,
    notSaved: NotSavedReporter? = null,
    // The platform's hand-off to other apps: with an export and [lockVault], Share and Open in… — the pick locks the
    // vault as a link handed to the browser does.
    shareHandoff: ShareHandoff? = null,
): VaultViewerComponent {
    val items = VaultObjectsItems(vaultObjects)
    val loader = LoadViewerImage(items = items, decode = decoder::decode, io = ioContext)
    val shredItem = ShredItem(vault = items, ioContext = ioContext)
    return DefaultVaultViewerComponent(
        componentContext = componentContext,
        observeGallery = ObserveGallery(items),
        observeAlbum = ObserveAlbum(items),
        load = loader::load,
        shred = { id -> shredItem(id) },
        filter = filter,
        controls = GalleryControls(order = order, query = query),
        startId = startId,
        onBack = onBack,
        openRange = items::openRange,
        playerFactory = players,
        display = display,
        mainContext = mainContext,
        ioContext = ioContext,
        releaseContext = releaseContext,
        openObject = items::open,
        pdfs = pdfs,
        pdfContext = pdfContext,
        links = links,
        lockVault = lockVault,
        exportTools = exportTools(items, exportPicker, notSaved, ioContext, shareHandoff, lockVault),
    )
}

/**
 * Build the gallery's image loader for one unlocked session.
 *
 * Session-scoped like everything else here: it reads through [vaultObjects], so it can decrypt only
 * while that session is open, and its in-memory cache holds decrypted previews that must not
 * outlive the lock. The loader keeps **no disk cache** — see `vaultImageLoader` for why that is a
 * hard rule and not a tuning choice.
 */
fun vaultImageLoader(
    context: PlatformContext,
    vaultObjects: VaultObjects,
): ImageLoader = vaultImageLoader(context, VaultObjectsItems(vaultObjects))
