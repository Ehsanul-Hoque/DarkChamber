package dev.ehsanfahad.darkchamber.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.core.designsystem.DarkChamberTheme
import dev.ehsanfahad.darkchamber.core.designsystem.text

/**
 * The countdown, a slim band at the top of every screen while shared copies are kept: [line], and Delete now. It takes
 * the status bar's space, so the screen below starts under it rather than behind it. It names nothing, and it is not
 * a live region — it changes every minute, and a screen reader re-reading it that often would bury everything else.
 */
@Composable
internal fun SharedCopiesStrip(
    line: Copy,
    onDeleteNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkChamberTheme.colors
    val spacing = DarkChamberTheme.spacing
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surfaceRaised)
                .windowInsetsPadding(WindowInsets.statusBars)
                .heightIn(min = 48.dp)
                .padding(start = spacing.spaceMd, end = spacing.spaceXs),
    ) {
        Text(
            text = line.text(),
            style = DarkChamberTheme.typography.body,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onDeleteNow) {
            Text(
                text = SharedCopiesFormat.deleteNow().text(),
                style = DarkChamberTheme.typography.label,
                color = colors.accent,
            )
        }
    }
}
