package dev.ehsanfahad.darkchamber.feature.vault.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.core.designsystem.DarkChamberTheme
import dev.ehsanfahad.darkchamber.core.designsystem.ExcludeFromPlatformStructures
import dev.ehsanfahad.darkchamber.core.designsystem.text

/*
 * The pieces every export window is built from: the window itself, its title, its lines, and its buttons' row.
 */

/** An export window: a dialog on the surface, with its own exclusion from the platform's structures. */
@Composable
internal fun ExportWindow(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnClickOutside = true)) {
        ExcludeFromPlatformStructures()
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(color = DarkChamberTheme.colors.surface, shape = DarkChamberTheme.shapes.large)
                    .padding(DarkChamberTheme.spacing.spaceLg),
            content = content,
        )
    }
}

/** A window's title. */
@Composable
internal fun ExportTitle(copy: Copy) {
    Text(text = copy.text(), style = DarkChamberTheme.typography.title, color = DarkChamberTheme.colors.textPrimary)
}

/** A line of a window, [top] below what is above it; [secondary] for what explains rather than reports. */
@Composable
internal fun ExportBody(
    copy: Copy,
    top: Dp = 0.dp,
    secondary: Boolean = false,
) {
    val colors = DarkChamberTheme.colors
    Text(
        text = copy.text(),
        style = DarkChamberTheme.typography.body,
        color = if (secondary) colors.textSecondary else colors.textPrimary,
        modifier = Modifier.padding(top = top),
    )
}

/** A button's words. */
@Composable
internal fun ExportLabel(
    copy: Copy,
    color: Color,
) {
    Text(text = copy.text(), style = DarkChamberTheme.typography.label, color = color)
}

/** A window's buttons one above the next, at its end, below what scrolls: for more than a row holds. */
@Composable
internal fun ExportStackedButtons(content: @Composable () -> Unit) {
    Column(
        horizontalAlignment = Alignment.End,
        modifier = Modifier.fillMaxWidth().padding(top = DarkChamberTheme.spacing.spaceMd),
    ) {
        content()
    }
}

/** A window's buttons, at its end, below what scrolls. */
@Composable
internal fun ExportButtons(content: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = DarkChamberTheme.spacing.spaceMd),
    ) {
        content()
    }
}
