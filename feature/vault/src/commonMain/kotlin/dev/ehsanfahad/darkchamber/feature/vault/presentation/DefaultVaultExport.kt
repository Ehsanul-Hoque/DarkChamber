package dev.ehsanfahad.darkchamber.feature.vault.presentation

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackHandler
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.doOnDestroy
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDetail
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportPicker
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.ExportCandidate
import dev.ehsanfahad.darkchamber.feature.vault.domain.ExportPlans
import dev.ehsanfahad.darkchamber.feature.vault.domain.ExportProgress
import dev.ehsanfahad.darkchamber.feature.vault.domain.ExportSelection
import dev.ehsanfahad.darkchamber.feature.vault.domain.PlanExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.WriteExport
import dev.ehsanfahad.darkchamber.feature.vault.domain.selectForExport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException

/**
 * What a screen needs to offer an export. The factory builds it; the screen's component makes its own
 * [DefaultVaultExport] from it.
 */
internal class ExportTools(
    val plan: PlanExport,
    val write: WriteExport,
    val picker: ExportPicker,
)

/**
 * One screen's export, start to result (see [VaultExport]). Runs on [scope] — the screen's — so a lock ends it.
 * [keepAwake] holds the screen on while the files are written, and lets it go at the result or when the screen goes.
 *
 * The plans are kept here, never in [state]: they hold byte ranges and replacement bytes, and state holds counts,
 * kinds and choices.
 *
 * detekt's function count is suppressed: eight are the intents [VaultExport] names, the rest the steps between them
 * (check, choose, pick, write, close); splitting the class to meet a count would put one set of steps in two places.
 */
@Suppress("TooManyFunctions")
internal class DefaultVaultExport(
    private val tools: ExportTools,
    private val scope: CoroutineScope,
    backHandler: BackHandler,
    lifecycle: Lifecycle,
    private val keepAwake: (Boolean) -> Unit = {},
) : VaultExport {
    private val _state = MutableValue<ExportState>(ExportState.Closed)
    override val state: Value<ExportState> = _state

    /** The files being exported, and how many more were selected whose names would not open. */
    private var candidates: List<ExportCandidate> = emptyList()
    private var unreadableNames = 0

    /** Every candidate's plan, once checking has finished. */
    private var plans: ExportPlans? = null

    private var work: Job? = null

    /** Set by a confirmed stop, read by the writing on its own thread. */
    @Volatile
    private var stopRequested = false

    /**
     * Back belongs to the export while it is on screen — ahead of a selection's back and of leaving the screen —
     * and to nothing here once it has closed.
     */
    private val back = BackCallback(isEnabled = false, priority = BackCallback.PRIORITY_MAX) { onBack() }

    /** Whether this export holds the screen awake now. */
    private var holdingAwake = false

    /** Set when the screen goes — a lock among the ways — after which nothing holds it awake. */
    private var gone = false

    init {
        backHandler.register(back)
        lifecycle.doOnDestroy {
            // The handler is the host's and outlives this screen: a callback left on it could take a later press.
            backHandler.unregister(back)
            // A lock ends the writing where it stands, still Writing: the screen is let go here, not by a result.
            gone = true
            holdAwake(false)
        }
        _state.subscribe {
            back.isEnabled = it != ExportState.Closed
            holdAwake(it is ExportState.Writing)
        }
    }

    /**
     * The screen is kept on while the files are written — a screen that sleeps backgrounds the app and the lock that
     * follows stops the export — and only then: checking and the picker leave it to the phone's own timer.
     */
    private fun holdAwake(on: Boolean) {
        val wanted = on && !gone
        if (wanted == holdingAwake) return
        holdingAwake = wanted
        keepAwake(wanted)
    }

    /**
     * Open the dialog for [candidates], checking each, with [unreadable] more selected whose names would not open —
     * those are counted, never checked or written.
     */
    fun start(
        candidates: List<ExportCandidate>,
        unreadable: Int,
    ) {
        if (_state.value != ExportState.Closed) return
        this.candidates = candidates
        unreadableNames = unreadable
        plans = null
        stopRequested = false
        // The one file of a one-file export, named in the title; never when another selected file has no name.
        val only = candidates.singleOrNull()?.takeIf { unreadable == 0 }
        _state.value =
            ExportState.Asking(
                files = candidates.size + unreadable,
                onlyName = only?.item?.name,
                checking = true,
                checked = 0,
                found = emptySet(),
                notCleaned = 0,
                couldNotClean = 0,
                unverified = 0,
                unreadable = unreadable,
                removeDetails = true,
                exportUncleanable = false,
                toExport = 0,
            )
        work =
            scope.launch {
                val planned =
                    tools.plan(candidates.map { it.id }) { checked, _ ->
                        // From the reading thread: the state is the screen's to change, so the count goes there —
                        // in order, ahead of the end of checking, which reaches the screen the same way.
                        scope.launch { updateAsking { it.copy(checked = checked) } }
                    }
                when (planned) {
                    // A lock: the vault is gone, and a dialog offering to export from it would be a lie.
                    is Outcome.Err -> close()

                    is Outcome.Ok -> checked(planned.value)
                }
            }
    }

    private fun checked(done: ExportPlans) {
        plans = done
        updateAsking { asking ->
            val selection = select(asking)
            asking.copy(
                checking = false,
                checked = candidates.size,
                found = done.categories.mapTo(mutableSetOf(), ::detailOf),
                notCleaned = done.asStored,
                couldNotClean = done.couldNotClean,
                unverified = selection.unverified,
                unreadable = selection.unreadable + unreadableNames,
                toExport = selection.entries.size,
                needsUpdate = selection.needsUpdate,
                cleanable = done.cleanable,
            )
        }
    }

    /** How each file leaves with the choices in [asking]; nothing until every file is checked. */
    private fun select(asking: ExportState.Asking): ExportSelection {
        val planned = plans ?: return ExportSelection(emptyList(), 0, 0, 0, 0)
        return selectForExport(candidates, planned, asking.removeDetails, asking.exportUncleanable)
    }

    private fun updateAsking(change: (ExportState.Asking) -> ExportState.Asking) {
        val asking = _state.value as? ExportState.Asking ?: return
        _state.value = change(asking)
    }

    private fun close() {
        work?.cancel()
        work = null
        plans = null
        candidates = emptyList()
        _state.value = ExportState.Closed
    }

    override fun setRemoveDetails(on: Boolean) = choose { it.copy(removeDetails = on) }

    override fun setExportUncleanable(on: Boolean) = choose { it.copy(exportUncleanable = on) }

    /** A choice changes what Save to… would write; before checking ends there is nothing to count yet. */
    private fun choose(change: (ExportState.Asking) -> ExportState.Asking) =
        updateAsking { asking ->
            val chosen = change(asking)
            if (plans == null) chosen else chosen.copy(toExport = select(chosen).entries.size)
        }

    override fun saveTo() {
        val asking = _state.value as? ExportState.Asking ?: return
        if (!asking.canSave()) return
        val selection = select(asking)
        _state.value = ExportState.Picking
        work =
            scope.launch {
                val destination =
                    try {
                        tools.picker.pickDestination(selection.entries.map { it.item })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // The picker could not be shown — no window to show it from, or on Android no app that
                        // shows it (ActivityNotFoundException): back to the dialog, as after a cancel.
                        null
                    }
                if (destination == null) {
                    _state.value = asking
                } else {
                    write(selection, destination)
                }
            }
    }

    private suspend fun write(
        selection: ExportSelection,
        destination: ExportDestination,
    ) {
        val entries = selection.entries
        val total = entries.sumOf { it.size }
        _state.value = ExportState.Writing(1, entries.size, 0, total)
        // The writer reports every buffered write — tens of thousands for a large video. The screen hears of a
        // new file, and of each thousandth of the whole, and nothing in between.
        var shownFile = 0
        var shownStep = -1L
        val result =
            tools.write(entries, destination, userStopped = { stopRequested }) { progress ->
                val step = if (total > 0) progress.written * PROGRESS_STEPS / total else 0L
                if (progress.file != shownFile || step != shownStep) {
                    shownFile = progress.file
                    shownStep = step
                    scope.launch { showProgress(progress) }
                }
            }
        _state.value =
            ExportState.Done(
                exported = result.exported,
                skipped = selection.skipped,
                unverified = result.couldNotVerify + selection.unverified,
                outOfSpace = result.outOfSpace,
                couldNotExport = result.couldNotExport + selection.unreadable + unreadableNames,
                notFinished = result.notFinished,
                needsUpdate = selection.needsUpdate,
            )
    }

    private fun showProgress(progress: ExportProgress) {
        val writing = _state.value as? ExportState.Writing ?: return
        _state.value = writing.copy(file = progress.file, written = progress.written)
    }

    override fun cancel() {
        if (_state.value !is ExportState.Asking) return
        close()
    }

    override fun requestStop() {
        val writing = _state.value as? ExportState.Writing ?: return
        if (writing.stopping) return
        _state.value = writing.copy(askingToStop = true)
    }

    override fun keepExporting() {
        val writing = _state.value as? ExportState.Writing ?: return
        _state.value = writing.copy(askingToStop = false)
    }

    override fun confirmStop() {
        val writing = _state.value as? ExportState.Writing ?: return
        if (!writing.askingToStop) return
        stopRequested = true
        _state.value = writing.copy(askingToStop = false, stopping = true)
    }

    /**
     * Back while the export is on screen is the export's: it cancels the dialog, asks to stop the writing (and, asked
     * again, carries on), and closes the result. The picker is the platform's window while it is open.
     */
    private fun onBack() {
        when (val now = _state.value) {
            is ExportState.Asking -> cancel()
            is ExportState.Writing -> if (now.askingToStop) keepExporting() else requestStop()
            is ExportState.Done -> dismiss()
            ExportState.Picking, ExportState.Closed -> Unit
        }
    }

    override fun dismiss() {
        if (_state.value !is ExportState.Done) return
        close()
    }
}

/** How finely the writing's progress reaches the screen: a thousandth of the whole. */
private const val PROGRESS_STEPS = 1_000L

/** Whether Save to… can be pressed: every file checked, and at least one to write with the choices as they are. */
internal fun ExportState.Asking.canSave(): Boolean = !checking && toExport > 0

/** Whether the dialog lists what was found: only while the cleaning is on — off, nothing is removed. */
internal fun ExportState.Asking.showsFound(): Boolean = removeDetails

/**
 * Whether the dialog offers to skip or export the files that could not be cleaned: only with the cleaning on, and
 * only when there are some to choose for.
 */
internal fun ExportState.Asking.offersChoice(): Boolean = removeDetails && couldNotClean > 0

/** What the Found list's place shows once the cleaning is on. */
internal enum class FoundShows {
    /** How far the check has got. */
    Checking,

    /** "Found:" and the kinds of detail. */
    Details,

    /** That the files checked held nothing to remove. */
    NothingFound,

    /** Nothing: no file could be checked, and the as-stored and couldn't-be-cleaned lines already say why. */
    Nothing,
}

/**
 * What the Found list's place shows for this dialog. "Nothing to remove" is said only of files that were checked: a
 * selection the check could clean none of shows nothing there.
 */
internal fun ExportState.Asking.foundShows(): FoundShows =
    when {
        checking -> FoundShows.Checking
        found.isNotEmpty() -> FoundShows.Details
        cleanable > 0 -> FoundShows.NothingFound
        else -> FoundShows.Nothing
    }

/** The dialog's name for a kind of detail the scrubber reports. */
private fun detailOf(category: ScrubCategory): ExportDetail =
    when (category) {
        ScrubCategory.Location -> ExportDetail.Location
        ScrubCategory.CameraMakeModel -> ExportDetail.CameraMakeModel
        ScrubCategory.DateTaken -> ExportDetail.DateTaken
        ScrubCategory.Software -> ExportDetail.Software
        ScrubCategory.OwnerSerial -> ExportDetail.OwnerSerial
        ScrubCategory.ExtraImages -> ExportDetail.ExtraImages
        ScrubCategory.Other -> ExportDetail.Other
    }
