package dev.ehsanfahad.darkchamber.feature.vault.presentation

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ehsanfahad.darkchamber.core.testing.UiTest
import dev.ehsanfahad.darkchamber.core.testing.setThemedContent
import dev.ehsanfahad.darkchamber.feature.vault.resources.Res
import dev.ehsanfahad.darkchamber.feature.vault.resources.files_added
import dev.ehsanfahad.darkchamber.feature.vault.resources.nothing_added
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test

/** The same lines as [ImportCopyResourcesTest], drawn by a composable: what a screen shows. */
class ImportCopyResourcesUiTest : UiTest() {
    @Test
    fun a_composable_draws_the_string_and_the_plural_from_resources() =
        runComposeUiTest {
            setThemedContent {
                Text(stringResource(Res.string.nothing_added))
                Text(pluralStringResource(Res.plurals.files_added, 1, 1))
                Text(pluralStringResource(Res.plurals.files_added, 3, 3))
            }

            onNodeWithText("Nothing was added.").assertIsDisplayed()
            onNodeWithText("1 file added to the vault.").assertIsDisplayed()
            onNodeWithText("3 files added to the vault.").assertIsDisplayed()
        }
}
