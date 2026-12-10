package dev.ehsanfahad.darkchamber.app.root

import coil3.ImageLoader
import coil3.PlatformContext
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.subscribe
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.essenty.lifecycle.doOnStop
import dev.ehsanfahad.darkchamber.app.VaultBootstrap
import dev.ehsanfahad.darkchamber.app.camera.ScratchClips
import dev.ehsanfahad.darkchamber.app.camera.UnavailableCamera
import dev.ehsanfahad.darkchamber.app.camera.UnknownFreeSpace
import dev.ehsanfahad.darkchamber.app.nowEpochMillis
import dev.ehsanfahad.darkchamber.app.share.ShareSheet
import dev.ehsanfahad.darkchamber.app.share.SharedCopiesKeeper
import dev.ehsanfahad.darkchamber.core.crypto.CryptoEngine
import dev.ehsanfahad.darkchamber.core.crypto.DchmCodec
import dev.ehsanfahad.darkchamber.core.crypto.VaultSession
import dev.ehsanfahad.darkchamber.core.model.ItemFilter
import dev.ehsanfahad.darkchamber.core.vault.NoThumbnails
import dev.ehsanfahad.darkchamber.core.vault.ThumbnailEncoder
import dev.ehsanfahad.darkchamber.core.vault.VaultObjects
import dev.ehsanfahad.darkchamber.feature.camera.api.CameraComponent
import dev.ehsanfahad.darkchamber.feature.camera.api.CameraController
import dev.ehsanfahad.darkchamber.feature.camera.api.CameraDestination
import dev.ehsanfahad.darkchamber.feature.camera.api.CameraSession
import dev.ehsanfahad.darkchamber.feature.camera.api.FreeSpace
import dev.ehsanfahad.darkchamber.feature.camera.cameraComponent
import dev.ehsanfahad.darkchamber.feature.camera.cameraSession
import dev.ehsanfahad.darkchamber.feature.vault.api.AlbumTileName
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryOrder
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryScope
import dev.ehsanfahad.darkchamber.feature.vault.api.LinkOpener
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenDisplay
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareHandoff
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultAlbumsComponent
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultGalleryComponent
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultImports
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPdfRenderer
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultPlayerFactory
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultViewerComponent
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerImageDecoder
import dev.ehsanfahad.darkchamber.feature.vault.api.label
import dev.ehsanfahad.darkchamber.feature.vault.vaultAlbumsComponent
import dev.ehsanfahad.darkchamber.feature.vault.vaultGalleryComponent
import dev.ehsanfahad.darkchamber.feature.vault.vaultImageLoader
import dev.ehsanfahad.darkchamber.feature.vault.vaultImports
import dev.ehsanfahad.darkchamber.feature.vault.vaultViewerComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.koin.core.Koin
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The unlocked child — **constructed with a live vault**, which is the structural gate invariant: a
 * decrypted-content screen cannot exist without a [VaultSession]. For now it exposes the [session]
 * and a manual [lock]; the real vault UI is Phase 1.
 *
 * It owns a **Koin session scope** holding the vault's session/storage/catalog (feature UI resolves
 * session-scoped deps from it in Phase 1). Locking — manually **or** on background (Essenty
 * `onStop`) — runs the teardown once: zeroize the MK, purge decrypted `tmp/` scratch, close the
 * catalog driver, dispose the scope, then hand control back to the gate (→ Locked). A session that
 * survives backgrounding is theater (hard rules #1/#5; no driver is left open on lock).
 */
interface UnlockedComponent : BackHandlerOwner {
    val session: VaultSession

    /**
     * The gallery's image loader, or `null` when the graph has no `PlatformContext` to build one
     * from — which in practice means a host test. On iOS the platform module binds one; on Android
     * the type *is* `android.content.Context`, so the application context registered at startup is
     * already one and the module must not declare a second (it would resolve to itself).
     *
     * It belongs to the **session**, not to the screen that draws with it: its memory cache holds
     * decrypted previews, and locking has to be able to empty that even while the app is in the
     * background, where a composition may not recompose at all.
     */
    val imageLoader: ImageLoader?

    /** The feature screens living inside the unlocked subtree. */
    val stack: Value<ChildStack<*, UnlockedChild>>

    /**
     * Whether the offer to leave the app is standing — i.e. whether a back press at the vault's own
     * grid has just been swallowed and is waiting for a second one.
     *
     * Published for the chrome to draw and for nothing else: the decision about what the next press
     * does is re-measured from a clock rather than read from this (see [backPressLeaves]), so a
     * notice left on screen by a late coroutine cannot let a press out of the app.
     */
    val leaveNotice: Value<Boolean>

    /**
     * What did not get saved where it was going — into the vault, or out to the folder an export chose;
     * from this session, or from one a lock ended — kept by the gate so a lock does not erase the news
     * of what it abandoned. Drawn whenever it is not empty.
     */
    val notSaved: StateFlow<NotSavedSummary>

    /** The user has read the not-saved notice; the next unlock will not repeat it. */
    fun dismissNotSaved()

    /** Lock now: tear down and return the gate to locked. */
    fun lock()

    /**
     * Open the album grid, as a sibling of the gallery rather than in place of it: unlocking still
     * lands on the user's files, and a folder list is the second surface.
     */
    fun openAlbums()

    /**
     * Leave the screen on top, if there is one under it.
     *
     * **The stack does not handle back itself.** The animation that draws the transition takes its
     * own `onBack` and calls it when the gesture finishes, so a stack also registered for back would
     * pop twice on one gesture. This is the single entry point, and [backHandler] — inherited from
     * [BackHandlerOwner] — is what the animation watches to drive the gesture.
     */
    fun onBack()
}

/** A screen inside the unlocked subtree. */
sealed interface UnlockedChild {
    /**
     * The item grid. The same child serves the whole vault, one album and the unfiled items — which
     * of those is decided when it is constructed, so [scope] is how the chrome above knows which
     * listing it is drawn over: whether to offer the way into albums, and what to say it is above.
     *
     * The feature's own [GalleryScope] rather than a boolean of this module's own. A flag could say
     * "not the whole vault" and no more, which was enough while the chrome only had an entry point
     * to hide and not a place to name — and two spellings of one fact is one of them going stale.
     */
    class Gallery(
        val component: VaultGalleryComponent,
        val scope: GalleryScope,
    ) : UnlockedChild

    class Albums(
        val component: VaultAlbumsComponent,
    ) : UnlockedChild

    /** The camera, opened on the listing beneath it and drawn full-screen over the chrome. */
    class Camera(
        val component: CameraComponent,
    ) : UnlockedChild

    /** The viewer, swiping through the listing that opened it, drawn full-screen over the chrome. */
    class Viewer(
        val component: VaultViewerComponent,
    ) : UnlockedChild
}

class DefaultUnlockedComponent(
    componentContext: ComponentContext,
    private val vault: VaultBootstrap.OpenVault,
    private val koin: Koin,
    // Handed to the feature components so host tests can drive them without a platform main looper.
    private val mainContext: CoroutineContext = Dispatchers.Main,
    // Where an import's encrypt runs. Never the main thread — a device run found key derivation
    // there and the UI froze; injected for the same reason as [mainContext].
    private val ioContext: CoroutineContext = Dispatchers.Default,
    // Where a listing's per-row metadata decrypt runs. Off the main thread in production for the
    // same reason the encrypt is, and injected for the same reason as the two above: a host test
    // reading a freshly pushed screen's state otherwise races a background dispatcher it cannot
    // drive, and passes or fails on how much slow work happened to come first.
    private val mapContext: CoroutineContext = Dispatchers.Default,
    // Where the viewer lets a player go. Off the main thread, so a lock is not held up by a decoder
    // that blocks as it shuts down; injected so a test can hold the release and see the lock finish.
    private val releaseContext: CoroutineContext = Dispatchers.Default,
    // Where each viewer runs its calls to an open PDF, one at a time — a new one per viewer, as the
    // viewer's own default makes; injected so a test can hold a close and see the lock finish first.
    private val pdfContext: () -> CoroutineContext = { Dispatchers.Default.limitedParallelism(1) },
    // How long the offer to leave stands after a back press at the grid.
    private val leaveWindow: Duration = LEAVE_WINDOW,
    // **Monotonic, and injected.** Monotonic because the app's own `nowEpochMillis()` is a wall
    // clock: a time sync, a timezone change or the user setting the clock moves it, and an offer
    // measured against it would either never expire or expire the instant it was made. Injected for
    // the same reason the dispatchers above are — a test that waits out a window on real elapsed
    // time is a test that passes because the machine was slow.
    private val timeSource: TimeSource = TimeSource.Monotonic,
    // The gate's record of what did not get saved where it was going. Passed in, never built here: it
    // has to outlive this subtree, because the lock that destroys the subtree is the usual reason a
    // photo was lost or an export stopped.
    private val notSavedRecord: NotSavedRecord,
    private val onLock: () -> Unit,
    /**
     * Leave the app. Called on the second back press at the vault's own grid.
     *
     * An **output callback**, like everything else this component is told to do rather than doing
     * itself — and here it has to be: a back press that reached a callback has been consumed, so
     * there is nothing left to re-dispatch, and a component that reached for the activity would have
     * to know what hosts it. The host wires this to finishing; the lock that follows is the ordinary
     * on-background teardown, which is why the notice can honestly say leaving locks the vault.
     */
    private val onLeave: () -> Unit,
) : UnlockedComponent,
    ComponentContext by componentContext {
    private val scope: Scope =
        koin.createScope("vault-session-${Random.nextULong()}", named(SESSION_SCOPE)).apply {
            declare(vault.session)
            declare(vault.storage)
            declare(vault.catalog)
            // The streaming object pipeline over this live session. random = the engine's
            // CSPRNG (the file_id / GCM nonce_prefix source); clock = wall time for created_at.
            val engine = koin.get<CryptoEngine>()
            declare(
                VaultObjects(
                    session = vault.session,
                    storage = vault.storage,
                    catalog = vault.catalog,
                    codec = DchmCodec(engine),
                    clock = ::nowEpochMillis,
                    random = engine::randomBytes,
                    mapContext = mapContext,
                    // Optional on purpose. A thumbnail is a cache: resolving the encoder strictly
                    // would turn a platform module that forgot to bind one into a vault that
                    // cannot be opened at all. Without it every item renders its type badge, which
                    // is a state the gallery has to handle anyway. The platform-module tests are
                    // what stop a missing binding going unnoticed.
                    thumbnails = koin.getOrNull<ThumbnailEncoder>() ?: NoThumbnails,
                ),
            )
        }

    /**
     * Built lazily so a graph without a `PlatformContext` — a host test — simply has no loader
     * rather than failing to construct the session. Lazy also means a vault opened and locked
     * without ever showing the gallery never builds one.
     *
     * Held as an explicit [Lazy] rather than a delegate so that [tearDown] can ask whether one was
     * ever built. Reading the value there would *construct* a loader for a session that never drew
     * a tile — allocating a cache in order to empty it.
     */
    private val lazyImageLoader: Lazy<ImageLoader?> =
        lazy {
            koin.getOrNull<PlatformContext>()?.let { context -> vaultImageLoader(context, scope.get()) }
        }

    override val imageLoader: ImageLoader? get() = lazyImageLoader.value

    /**
     * Parent of every feature coroutine in this session. Cancelling it is the **first** thing lock
     * does, so work that has not yet entered a blocking call stops before the MK is zeroized rather
     * than running on against a dead session.
     *
     * Lock deliberately does not *wait*: `lock()` runs on the UI thread (the button, Android
     * `onStop`, iOS `didEnterBackground`), so awaiting a multi-second import would freeze the app
     * and delay zeroizing the key — the opposite of what hard rule #5 asks for. It does not need to:
     * `VaultObjects` guards the source it streams from, so an encrypt already in flight notices the
     * closed session within a buffered read and aborts, leaving no object, row or scratch behind.
     */
    private val featureWork = SupervisorJob()

    /**
     * The import batch, owned by the **session** rather than by the gallery: navigating
     * away from a screen must not abandon fifty photos half-imported, while locking must stop them.
     * Parented to [featureWork], which lock cancels first, so a lock ends an import before the MK it
     * is encrypting against is zeroized. It holds no session reference of its own beyond the
     * `VaultObjects` in this scope, so closing the scope leaves nothing behind (hard rule #5).
     */
    private val imports: VaultImports =
        vaultImports(
            vaultObjects = scope.get(),
            photoPicker = koin.get(),
            filePicker = koin.get(),
            scope = CoroutineScope(mainContext + featureWork),
            ioContext = ioContext,
        ).also { scope.declare(it) }

    /**
     * Share and Open in…: the platform's sheet over the app's one keeper of shared copies — or `null`, and neither is
     * offered, when either is missing from the graph or the keeper has no folder for copies.
     */
    private val shareHandoff: ShareHandoff? =
        koin.getOrNull<ShareSheet>()?.let { sheet -> koin.getOrNull<SharedCopiesKeeper>()?.handoff(sheet) }

    /**
     * The camera's share of this session, built **once**: its video lane holds one clip at a time
     * across every camera opened in this unlock, so a camera reopened while a clip still encrypts
     * finds it busy, and its quality is remembered until the lock. Parented to [featureWork] like the
     * imports, so a lock abandons a clip mid-encrypt before the MK it uses is zeroized; what that
     * abandons is reported to the gate's record, which the lock does not reach.
     */
    private val cameraSession: CameraSession =
        cameraSession(
            vaultObjects = scope.get(),
            clips = ScratchClips(vault.storage),
            // Optional, for the camera's reason: without a reader, recording refuses and says it
            // could not check the space, rather than guessing.
            freeSpace = koin.getOrNull<FreeSpace>() ?: UnknownFreeSpace,
            saveScope = CoroutineScope(mainContext + featureWork),
            notSaved = notSavedRecord,
            // The import's dispatcher: a whole photo or clip goes through AES-GCM.
            ioContext = ioContext,
            clock = ::nowEpochMillis,
        )

    private val navigation = StackNavigation<Config>()

    override val stack: Value<ChildStack<*, UnlockedChild>> =
        childStack(
            source = navigation,
            initialConfiguration = Config.Gallery(),
            // No state preservation, deliberately. A saved stack would be written into the platform's
            // saved-instance state — i.e. to disk — and the configs that will join Gallery carry item
            // ids. There is nothing to restore anyway: the session never survives process death, so a
            // relaunch always starts Locked (hard rules #1/#5).
            serializer = null,
            // **False, and deliberately.** The navigation animation takes its own `onBack` and calls
            // it when a back gesture finishes; a stack registered for back as well would pop twice
            // on one gesture. `onBack` below is the one place a pop happens, and a test drives the
            // host's dispatcher to prove nothing here answers a press on its own.
            handleBackButton = false,
            childFactory = ::createChild,
        )

    private var tornDown = false

    private val _leaveNotice = MutableValue(false)
    override val leaveNotice: Value<Boolean> = _leaveNotice

    /**
     * When the standing offer to leave was made, or null when none is. A [TimeMark] rather than a
     * boolean, because the offer expires by elapsed time and not by anything happening.
     */
    private var leaveArmedAt: TimeMark? = null

    /**
     * Takes the notice back off the screen. Purely cosmetic — see [backPressLeaves] — and parented to
     * [featureWork], so a lock ends it with everything else this session owns.
     */
    private var noticeWork: Job? = null
    private val noticeScope = CoroutineScope(mainContext + featureWork)

    /**
     * Back at the vault's own grid: swallow the first press and offer to leave instead.
     *
     * **Enabled only while the grid is the one screen.** Above it, back belongs to the navigation
     * animation, which registers itself only while there is something to pop and which draws the
     * transition; and above that a live selection keeps winning, because the item grid's callback
     * lives in a child context and so outranks this one. That ordering is why this is registered on
     * the host's handler here at the gate rather than inside a screen.
     */
    private val leaveBack = BackCallback(isEnabled = false) { onBackAtRoot() }

    init {
        // Auto-lock on background. A manual lock() sets tornDown before the ensuing destroy re-fires
        // onStop, so the guard stops a re-entrant second lock; onDestroy is the last-resort net.
        lifecycle.doOnStop { if (!tornDown) lock() }
        lifecycle.doOnDestroy { tearDown() }

        backHandler.register(leaveBack)
        // And give it back: the handler belongs to the host and outlives this subtree, so a callback
        // left on it is one a later press can still reach — and left enabled it would swallow a press
        // meant for the lock screen in order to offer to leave a session that no longer exists. This
        // module has shipped that defect once already.
        lifecycle.doOnDestroy { backHandler.unregister(leaveBack) }

        val navigated =
            stack.subscribe { current ->
                leaveBack.isEnabled = current.backStack.isEmpty()
                // Any navigation starts over. A press at the grid, a trip into albums and a press on the
                // way back is three presses by one finger, and the third must not confirm the first —
                // the offer was made about a screen the user has since left.
                disarmLeave()
            }
        lifecycle.doOnDestroy(navigated::cancel)
    }

    override val session: VaultSession get() = vault.session

    override val notSaved: StateFlow<NotSavedSummary> get() = notSavedRecord.summary

    override fun dismissNotSaved() = notSavedRecord.clear()

    override fun lock() {
        if (tornDown) return // already locking/locked — signal the gate exactly once
        tearDown()
        onLock()
    }

    private fun tearDown() {
        if (tornDown) return
        tornDown = true
        featureWork.cancel() // stop feature coroutines BEFORE the session they run against dies
        vault.session.close() // zeroize MK (hard rule #5)
        vault.storage.purgeTmp() // wipe decrypted scratch (hard rule #1)
        // The same rule, one layer up: the image loader keeps decrypted previews in memory so the
        // grid does not re-decrypt on every scroll, and they are as much vault content as the
        // scratch just purged. Without this a locked app still holds pictures of the user's files,
        // and nothing about it looks wrong.
        if (lazyImageLoader.isInitialized()) lazyImageLoader.value?.memoryCache?.clear()
        vault.catalog.close() // close the SqlDriver (no leak on lock)
        scope.close() // dispose the session scope
    }

    /**
     * `pushNew`, not `push`: a stack may not hold the same configuration twice, and Decompose throws
     * if asked to. Two taps on this before the first push lands is an ordinary thing for a finger to
     * do, and it must not be a crash.
     */
    override fun openAlbums() = navigation.pushNew(Config.Albums)

    // The one place the stack pops. `pop()` with nothing beneath is a no-op, so leaving the first
    // screen is the host's business rather than something to guard against here.
    //
    // Except the camera, which is left through its own close, as ✕ leaves it: a recording in
    // progress is finalized and handed to the save lane before the camera pops itself. Popping it
    // here would destroy the screen mid-recording, and a destroyed camera abandons its clip.
    //
    // And the viewer, left through its own back so the item last viewed is reported on the way out —
    // a plain pop would return to the grid without it.
    override fun onBack() {
        when (val top = stack.value.active.instance) {
            is UnlockedChild.Camera -> top.component.close()
            is UnlockedChild.Viewer -> top.component.back()
            else -> navigation.pop()
        }
    }

    /**
     * A back press with the grid as the only screen, where there is nothing to pop and the press used
     * to fall through to the system — which backgrounds the app, and backgrounding locks the vault.
     * So the press is answered here: the first one offers to leave, a second one inside the window
     * takes the offer.
     */
    private fun onBackAtRoot() {
        if (backPressLeaves(leaveArmedAt?.elapsedNow(), leaveWindow)) {
            disarmLeave()
            onLeave()
            return
        }
        leaveArmedAt = timeSource.markNow()
        _leaveNotice.value = true
        noticeWork?.cancel()
        noticeWork =
            noticeScope.launch {
                delay(leaveWindow)
                disarmLeave()
            }
    }

    /** No offer standing, and nothing on screen saying there is. */
    private fun disarmLeave() {
        noticeWork?.cancel()
        noticeWork = null
        leaveArmedAt = null
        _leaveNotice.value = false
    }

    /**
     * The name of the album currently being opened, from the grid that is showing it to the screen
     * being built for it — paired with that album's id, so a name can never reach another screen.
     *
     * **Not in the [Config]**, and that is the whole reason this field exists. Configs are compared,
     * kept in the stack for as long as the screen is, and serialized by any host that preserves
     * state; a decrypted album name belongs in none of that. This is set as the grid's callback
     * fires, read by the child factory the push runs synchronously, and cleared on the way out — so
     * it holds a decrypted name for the length of one navigation and nothing restores or persists
     * it. Null leaves the screen to read its own name from the catalog, as every other way in does.
     */
    private var openingAlbum: Pair<String, AlbumTileName>? = null

    /**
     * The order and search the grid was showing as a tile was tapped, for the viewer being built for
     * that tap.
     *
     * **Not in the [Config]**, for [openingAlbum]'s reason and a stronger one: a search is a fragment
     * of a file name the user typed. Set, pushed, cleared in one call — the push builds the child
     * synchronously — so it exists only while that one viewer is built, and no other screen can see
     * it; keying it to the config as well was tried and could not be told apart. A viewer built with
     * no handoff (a host that restored the stack, a way in other than a tile) shows newest first,
     * unsearched.
     */
    private var openingViewer: Pair<GalleryOrder, String>? = null

    private fun createChild(
        config: Config,
        context: ComponentContext,
    ): UnlockedChild =
        when (config) {
            is Config.Gallery -> {
                // VaultObjects comes from the session scope, so the gallery cannot outlive the
                // session; the import batch is the session's, and the gallery only watches it.
                val gallery =
                    vaultGalleryComponent(
                        componentContext = context,
                        vaultObjects = scope.get(),
                        imports = imports,
                        mainContext = mainContext + featureWork,
                        // The same dispatcher the import's encrypt uses, for the same reason: an album
                        // rename or delete is a blocking write, and the main thread is where it would be
                        // felt.
                        ioContext = ioContext,
                        filter = config.filter.toItemFilter(),
                        // What the album grid already knew this album was called, so the bar above has
                        // its name in this first frame rather than a catalog round trip later. Matched
                        // on the id: a name left over from anything else is not this screen's.
                        openedAlbumName =
                            (config.filter as? Config.Filter.Album)?.let { album ->
                                openingAlbum?.takeIf { it.first == album.idHex }?.second
                            },
                        // An album that has been deleted, or that disappeared while being looked at, has
                        // no screen left to be. `pop`, not a push: this child *is* the album, so leaving
                        // it means going back to whatever opened it — which is the album grid.
                        onLeaveAlbum = { navigation.pop() },
                        // The camera opens on this listing: the config's own filter, so its photos go
                        // where an import from here would. `pushNew` for the reason the albums entry
                        // gives — a double tap must be one camera, not a duplicate-config exception.
                        onOpenCamera = { navigation.pushNew(Config.Camera(config.filter)) },
                        // A tile tapped outside selecting opens the viewer on this listing. Set, pushed,
                        // cleared — as the album name is — so the order and the typed search reach the
                        // viewer being built and nothing holds them afterwards. `pushNew` for the reason
                        // the camera's entry gives: a double tap is one viewer.
                        onOpenItem = { id, order, query ->
                            openingViewer = order to query
                            navigation.pushNew(Config.Viewer(config.filter, id.toHex()))
                            openingViewer = null
                        },
                        // Optional, for the decoder's reason: without a picker the selection bar offers no
                        // Export. With one, the record a lock's losses go to — the same one the camera reports
                        // into, shown on the next unlocked screen.
                        exportPicker = koin.getOrNull<ExportPicker>(),
                        notSaved = notSavedRecord,
                        // Optional, for the decoder's reason: without it an export lets the screen sleep on the
                        // phone's timer, and the lock that follows stops it.
                        display = koin.getOrNull<ScreenDisplay>(),
                        // Share and Open in…, with this subtree's own lock, which a pick calls: the app picked
                        // opens beside or over the vault, which must not stay open there.
                        shareHandoff = shareHandoff,
                        lockVault = ::lock,
                    )
                // Read back off the component rather than mapped from the config a second time.
                // The feature decides what its filter means for a screen, and it publishes that
                // once at construction — so this cannot disagree with the screen it labels.
                UnlockedChild.Gallery(component = gallery, scope = gallery.state.value.scope)
            }

            Config.Albums -> {
                UnlockedChild.Albums(
                    vaultAlbumsComponent(
                        componentContext = context,
                        vaultObjects = scope.get(),
                        mainContext = mainContext + featureWork,
                        // Tapping an album pushes a gallery filtered to it, so the item grid is one
                        // screen serving three listings rather than three screens to keep in agreement.
                        // `pushNew` for the same reason as the albums entry above, and here it is
                        // reachable with one finger: a double tap on an album tile fires this twice
                        // before the first screen is on top, and two identical configs is an exception
                        // rather than a second screen.
                        onOpenAlbum = { id, name ->
                            val idHex = id.toHex()
                            // Set, pushed, cleared — the push builds the child synchronously, so the
                            // name is read inside this call and nothing holds it afterwards. Cleared
                            // even when the push is dropped as a duplicate.
                            openingAlbum = name?.let { idHex to it }
                            navigation.pushNew(Config.Gallery(Config.Filter.Album(idHex)))
                            openingAlbum = null
                        },
                        onOpenUnfiled = { navigation.pushNew(Config.Gallery(Config.Filter.Unfiled)) },
                    ),
                )
            }

            is Config.Camera -> {
                UnlockedChild.Camera(
                    cameraComponent(
                        componentContext = context,
                        // **The session's, not the screen's.** Closing the camera destroys this child
                        // while a photo or a clip may still be saving, and it was taken on purpose; only
                        // a lock — cancelling [featureWork] — may abandon it.
                        session = cameraSession,
                        // Optional, for the thumbnail encoder's reason: see [UnavailableCamera].
                        camera = koin.getOrNull<CameraController>() ?: UnavailableCamera,
                        destination = config.filter.toCameraDestination(),
                        // The app's one sentence for a name that will not open, from the feature that
                        // draws every other damaged name, so the camera never spells it.
                        unreadableNameLabel = AlbumTileName.Unreadable.label(),
                        onClose = { navigation.pop() },
                        mainContext = mainContext + featureWork,
                        // The last-shot tile opens the viewer over the camera's own listing, at the shot,
                        // with no handoff: newest first and unsearched, which is the camera's order. The
                        // camera underneath stops while covered, releasing the hardware; back returns to
                        // it still filing into the same place. `pushNew` for a double tap.
                        onOpenLastShot = { id -> navigation.pushNew(Config.Viewer(config.filter, id.toHex())) },
                    ),
                )
            }

            is Config.Viewer -> {
                val shown = openingViewer
                UnlockedChild.Viewer(
                    vaultViewerComponent(
                        componentContext = context,
                        vaultObjects = scope.get(),
                        // Optional, for the thumbnail encoder's reason: without one, a picture page
                        // says it can't be shown rather than the vault failing to open.
                        decoder = koin.getOrNull<ViewerImageDecoder>() ?: UndecodableImages,
                        filter = config.filter.toItemFilter(),
                        startId = config.startIdHex.hexToBytes(),
                        order = shown?.first ?: GalleryOrder.Newest,
                        query = shown?.second.orEmpty(),
                        // Pop, then hand the grid now on top the item last viewed, so it can bring it
                        // into view. Whatever opened the viewer is what back returns to.
                        onBack = { lastViewedId ->
                            navigation.pop {
                                (stack.value.active.instance as? UnlockedChild.Gallery)
                                    ?.component
                                    ?.revealItem(lastViewedId)
                            }
                        },
                        // Optional, for the decoder's reason: without them a video or audio page
                        // shows its badge, as before playback, and a video page has no orientation
                        // button or brightness slide. Both platform modules bind them, and a test on
                        // each says so.
                        players = koin.getOrNull<VaultPlayerFactory>(),
                        display = koin.getOrNull<ScreenDisplay>(),
                        // Optional for the same reason: without it a PDF page shows its badge. Both
                        // platform modules bind one (Android's says it cannot show PDFs before 11).
                        pdfs = koin.getOrNull<VaultPdfRenderer>(),
                        pdfContext = pdfContext(),
                        // Optional too: without it no link opens. With it, this subtree's own lock —
                        // the Lock button's — which the viewer calls once a browser has taken an
                        // address: the browser can open beside the app, where nothing else would lock.
                        links = koin.getOrNull<LinkOpener>(),
                        lockVault = ::lock,
                        // As the gallery's: without a picker no Export; a lock's losses go to the record.
                        exportPicker = koin.getOrNull<ExportPicker>(),
                        notSaved = notSavedRecord,
                        // As the gallery's; the pick calls the lock above.
                        shareHandoff = shareHandoff,
                        mainContext = mainContext + featureWork,
                        // Reading, decrypting and decoding a page, and shredding: all blocking.
                        ioContext = ioContext,
                        releaseContext = releaseContext,
                    ),
                )
            }
        }

    /**
     * A screen's address inside the unlocked subtree. Configs carry **ids only** — never a session,
     * never decrypted bytes, never text the user typed — which is what keeps [Viewer] safe to hold.
     */
    private sealed interface Config {
        data class Gallery(
            val filter: Filter = Filter.All,
        ) : Config

        data object Albums : Config

        /** The camera, filing into and counting [filter] — the listing it was opened from. */
        data class Camera(
            val filter: Filter,
        ) : Config

        /**
         * The viewer on [filter]'s listing, opened at the item [startIdHex]. **No order and no
         * search here**: a search is part of a file name the user typed, and a config is compared,
         * held for the screen's life and serialized by a host that preserves state. Both arrive
         * through [openingViewer] instead.
         */
        data class Viewer(
            val filter: Filter,
            val startIdHex: String,
        ) : Config

        /**
         * Which items a gallery child lists.
         *
         * **The album id is hex, not a `ByteArray`.** Configs are compared for equality — that is how
         * the stack decides whether a push is a new screen — and they are serialized when a host
         * preserves state. `ByteArray` breaks both: its equality is identity, so two configs naming
         * the same album would never match, and an array is not something a config serializer can
         * round-trip. Converted back at the component boundary, which is the only place that needs
         * the bytes.
         */
        sealed interface Filter {
            data object All : Filter

            data object Unfiled : Filter

            data class Album(
                val idHex: String,
            ) : Filter
        }
    }

    private fun Config.Filter.toItemFilter(): ItemFilter =
        when (this) {
            Config.Filter.All -> ItemFilter.All
            Config.Filter.Unfiled -> ItemFilter.Unfiled
            is Config.Filter.Album -> ItemFilter.Album(idHex.hexToBytes())
        }

    private fun Config.Filter.toCameraDestination(): CameraDestination =
        when (this) {
            Config.Filter.All -> CameraDestination.AllItems
            Config.Filter.Unfiled -> CameraDestination.Unfiled
            is Config.Filter.Album -> CameraDestination.Album(idHex.hexToBytes())
        }

    private companion object {
        const val SESSION_SCOPE = "VaultSession"
    }
}

/**
 * Hex, both ways, for carrying an id through a config.
 *
 * Hand-rolled rather than the stdlib's `toHexString` / `hexToByteArray`, which are still behind an
 * experimental opt-in: an id crossing a navigation boundary is not the place to take one on, and
 * these are four lines each.
 *
 * Lowercase and fixed-width per byte, so the same id always produces the same string — that matters,
 * because config equality is what the stack uses to decide whether a push is a new screen.
 */
private fun ByteArray.toHex(): String =
    joinToString("") { byte ->
        val value = byte.toInt() and 0xFF
        "${HEX[value shr 4]}${HEX[value and 0x0F]}"
    }

private fun String.hexToBytes(): ByteArray =
    ByteArray(length / 2) { i ->
        ((HEX.indexOf(this[i * 2]) shl 4) or HEX.indexOf(this[i * 2 + 1])).toByte()
    }

private const val HEX = "0123456789abcdef"
