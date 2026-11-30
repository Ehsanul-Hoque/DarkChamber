package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import dev.ehsanfahad.darkchamber.feature.vault.resources.Res
import dev.ehsanfahad.darkchamber.feature.vault.resources.files_added
import dev.ehsanfahad.darkchamber.feature.vault.resources.nothing_added
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The import summary's lines, read from the module's resources the way a non-composable caller reads
 * them. The expected text is the English a user reads, written out: a resource edit that changes it
 * fails here.
 */
class ImportCopyResourcesTest : ResourceTest() {
    @Test
    fun aBatchThatAddedNothingSaysSo() =
        runTest {
            assertEquals("Nothing was added.", getString(Res.string.nothing_added))
        }

    @Test
    fun theAddedCountAgreesWithItsNoun() =
        runTest {
            assertEquals("1 file added to the vault.", getPluralString(Res.plurals.files_added, 1, 1))
            assertEquals("2 files added to the vault.", getPluralString(Res.plurals.files_added, 2, 2))
            assertEquals("21 files added to the vault.", getPluralString(Res.plurals.files_added, 21, 21))
        }
}
