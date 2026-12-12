package dev.ehsanfahad.darkchamber.feature.vault.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.core.designsystem.DarkChamberTheme
import dev.ehsanfahad.darkchamber.core.designsystem.text
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportDetail
import dev.ehsanfahad.darkchamber.feature.vault.api.ExportState
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareKeep
import dev.ehsanfahad.darkchamber.feature.vault.api.VaultExport
import kotlin.time.Duration

/**
 * Whatever of an export is on screen: its dialog, the writing, the stop question, the result — each its own window,
 * so each excludes itself from the platform's structures. Nothing while it is closed, or while the platform's
 * picker, share sheet or app chooser is up.
 */
@Composable
internal fun ExportScreens(export: VaultExport) {
    val state by export.state.subscribeAsState()
    when (val now = state) {
        is ExportState.Asking -> ExportDialog(now, export)
        is ExportState.Writing -> ExportWriting(now, export)
        is ExportState.Done -> ExportResult(now, onDone = export::dismiss)
        ExportState.Picking, ExportState.Handing, ExportState.Closed -> Unit
    }
}

/**
 * What leaves and what the cleaning removes, the choices, and Save to… — after `LinkDialog`: the words scroll,
 * the buttons never leave the screen. The Found list keeps its place while the files are checked, saying so there.
 * Where files can be handed to another app, the share's part follows — the time choice, its notes — and the buttons
 * stack in [actions]' order.
 */
@Composable
private fun ExportDialog(
    asking: ExportState.Asking,
    export: VaultExport,
) {
    val spacing = DarkChamberTheme.spacing
    ExportWindow(onDismiss = export::cancel) {
        Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            ExportTitle(ExportFormat.title(asking.files, asking.onlyName))
            DetailsSwitch(on = asking.removeDetails, onChange = export::setRemoveDetails)
            if (asking.showsFound() && asking.foundShows() != FoundShows.Nothing) {
                Found(asking)
            }
            for (note in ExportFormat.dialogNotes(asking)) {
                ExportBody(note, top = spacing.spaceSm)
            }
            if (asking.offersChoice()) {
                UncleanableChoice(
                    count = asking.couldNotClean,
                    exportThem = asking.exportUncleanable,
                    onChoose = export::setExportUncleanable,
                )
            }
            ExportBody(ExportFormat.leavesVault(), top = spacing.spaceSm, secondary = true)
            ExportBody(ExportFormat.namesKept(), top = spacing.spaceXs, secondary = true)
            if (asking.offersShare()) {
                SharePart(asking, onKeep = export::setKeep)
            }
        }
        if (asking.stacksActions()) {
            ExportStackedButtons {
                for (action in asking.actions()) ActionButton(action, asking, export)
            }
        } else {
            ExportButtons {
                for (action in asking.actions()) ActionButton(action, asking, export)
            }
        }
    }
}

/** One of the dialog's buttons: Cancel always works; the rest wait until something can leave. */
@Composable
private fun ActionButton(
    action: ExportAction,
    asking: ExportState.Asking,
    export: VaultExport,
) {
    val colors = DarkChamberTheme.colors
    val enabled = action == ExportAction.Cancel || asking.canSave()
    val (label, onClick) =
        when (action) {
            ExportAction.OpenIn -> ExportFormat.openIn() to export::openIn
            ExportAction.Share -> ExportFormat.share() to export::share
            ExportAction.SaveTo -> ExportFormat.saveTo() to export::saveTo
            ExportAction.Cancel -> ExportFormat.cancel() to export::cancel
        }
    val color =
        when {
            action == ExportAction.Cancel -> colors.textPrimary
            enabled -> colors.accent
            else -> colors.textSecondary
        }
    TextButton(onClick = onClick, enabled = enabled) {
        ExportLabel(label, color)
    }
}

/**
 * The share's part of the dialog, below Save to…'s: how long the copies are kept, where the platform keeps them that
 * long; what sharing does; and, after a share was asked for, that the copies would not fit.
 */
@Composable
private fun SharePart(
    asking: ExportState.Asking,
    onKeep: (Duration) -> Unit,
) {
    val spacing = DarkChamberTheme.spacing
    if (asking.showsKeepChoice()) {
        ExportBody(ExportFormat.keepHeading(), top = spacing.spaceMd)
        Column(modifier = Modifier.selectableGroup().padding(top = spacing.spaceXs)) {
            for (keep in ShareKeep.choices) {
                Choice(ExportFormat.keepOption(keep), selected = keep == asking.keep) { onKeep(keep) }
            }
        }
    }
    for (note in ExportFormat.shareNotes(asking)) {
        ExportBody(note, top = spacing.spaceSm, secondary = true)
    }
    ExportFormat.noRoom(asking)?.let { ExportBody(it, top = spacing.spaceSm) }
}

/** The switch, its label beside it, the whole row one control a screen reader hears as a switch. */
@Composable
private fun DetailsSwitch(
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val colors = DarkChamberTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = DarkChamberTheme.spacing.spaceSm)
                .heightIn(min = 48.dp)
                .toggleable(value = on, role = Role.Switch, onValueChange = onChange),
    ) {
        Text(
            text = ExportFormat.removeDetails().text(),
            style = DarkChamberTheme.typography.body,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = on,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = colors.accent, checkedThumbColor = colors.onAccent),
        )
    }
}

/**
 * "Found:" and the kinds of detail, that the files checked held nothing, or — while checking — how far the check has
 * got, in the same place ([foundShows] decides).
 */
@Composable
private fun Found(asking: ExportState.Asking) {
    val spacing = DarkChamberTheme.spacing
    Column(modifier = Modifier.heightIn(min = FOUND_MIN_HEIGHT).padding(top = spacing.spaceXs)) {
        when (asking.foundShows()) {
            FoundShows.Checking -> {
                ExportBody(ExportFormat.checking(asking.checked, asking.files), secondary = true)
            }

            FoundShows.NothingFound -> {
                ExportBody(ExportFormat.nothingFound(), secondary = true)
            }

            FoundShows.Details -> {
                ExportBody(ExportFormat.found())
                for (detail in ExportDetailOrder.filter { it in asking.found }) {
                    ExportBody(ExportFormat.category(detail), top = spacing.spaceXs, secondary = true)
                }
            }

            FoundShows.Nothing -> {}
        }
    }
}

/** Skip them (the default) or export them as stored: two choices, one selected, read as a group. */
@Composable
private fun UncleanableChoice(
    count: Int,
    exportThem: Boolean,
    onChoose: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.selectableGroup().padding(top = DarkChamberTheme.spacing.spaceXs)) {
        Choice(ExportFormat.skipUncleanable(count), selected = !exportThem) { onChoose(false) }
        Choice(ExportFormat.exportUncleanable(count), selected = exportThem) { onChoose(true) }
    }
}

@Composable
private fun Choice(
    label: Copy,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val colors = DarkChamberTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = colors.accent, unselectedColor = colors.textSecondary),
        )
        Text(
            text = label.text(),
            style = DarkChamberTheme.typography.body,
            color = colors.textPrimary,
            modifier = Modifier.padding(start = DarkChamberTheme.spacing.spaceXs),
        )
    }
}

/**
 * The writing holds the screen: which file of how many, the bar, the keep-open line, and Stop. Back, or a tap
 * outside, asks to stop as Stop does; the question is its own window over it.
 */
@Composable
private fun ExportWriting(
    writing: ExportState.Writing,
    export: VaultExport,
) {
    val colors = DarkChamberTheme.colors
    val spacing = DarkChamberTheme.spacing
    ExportWindow(onDismiss = export::requestStop) {
        ExportTitle(ExportFormat.exporting(writing))
        LinearProgressIndicator(
            progress = { writtenFraction(writing) },
            color = colors.accent,
            trackColor = colors.surfaceRaised,
            modifier = Modifier.fillMaxWidth().padding(top = spacing.spaceSm),
        )
        ExportBody(ExportFormat.keepOpen(writing), top = spacing.spaceSm, secondary = true)
        ExportButtons {
            if (writing.stopping) {
                ExportBody(ExportFormat.stopping(), secondary = true)
            } else {
                TextButton(onClick = export::requestStop) {
                    ExportLabel(ExportFormat.stop(), colors.textPrimary)
                }
            }
        }
    }
    if (writing.askingToStop) {
        ExportWindow(onDismiss = export::keepExporting) {
            ExportTitle(ExportFormat.stopQuestion(writing))
            ExportBody(ExportFormat.stopExplanation(writing), top = spacing.spaceSm, secondary = true)
            ExportButtons {
                TextButton(onClick = export::keepExporting) {
                    ExportLabel(ExportFormat.keepExporting(writing), colors.textPrimary)
                }
                TextButton(onClick = export::confirmStop) {
                    ExportLabel(ExportFormat.stopConfirm(writing), colors.accent)
                }
            }
        }
    }
}

/** What came of it, kept until Done. */
@Composable
private fun ExportResult(
    done: ExportState.Done,
    onDone: () -> Unit,
) {
    val spacing = DarkChamberTheme.spacing
    ExportWindow(onDismiss = onDone) {
        Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            ExportTitle(ExportFormat.resultTitle(done))
            for (line in ExportFormat.resultLines(done)) {
                ExportBody(line, top = spacing.spaceSm)
            }
        }
        ExportButtons {
            TextButton(onClick = onDone) {
                ExportLabel(ExportFormat.done(), DarkChamberTheme.colors.accent)
            }
        }
    }
}

/** How much of the writing is done, from 0 to 1: bytes read over the items' stored sizes. */
internal fun writtenFraction(writing: ExportState.Writing): Float =
    if (writing.total <= 0) 0f else (writing.written.toFloat() / writing.total).coerceIn(0f, 1f)

/** The order the Found list names the kinds in: where, with what, when, by whom — then the rest. */
internal val ExportDetailOrder: List<ExportDetail> =
    listOf(
        ExportDetail.Location,
        ExportDetail.CameraMakeModel,
        ExportDetail.DateTaken,
        ExportDetail.OwnerSerial,
        ExportDetail.Software,
        ExportDetail.ExtraImages,
        ExportDetail.Other,
    )

/** The Found list's least height: the kinds fill it in without moving what is below. */
private val FOUND_MIN_HEIGHT: Dp = 72.dp
