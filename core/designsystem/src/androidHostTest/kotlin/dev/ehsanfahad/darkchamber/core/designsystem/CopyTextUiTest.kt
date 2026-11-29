package dev.ehsanfahad.darkchamber.core.designsystem

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ehsanfahad.darkchamber.core.testing.UiTest
import dev.ehsanfahad.darkchamber.core.testing.resources.Res
import dev.ehsanfahad.darkchamber.core.testing.resources.apples
import dev.ehsanfahad.darkchamber.core.testing.resources.plain
import dev.ehsanfahad.darkchamber.core.testing.resources.two_arguments
import dev.ehsanfahad.darkchamber.core.testing.resources.wrapped
import dev.ehsanfahad.darkchamber.core.testing.setThemedContent
import kotlin.test.Test

/**
 * A screen draws a [Copy] with [text]: the same words [resolve] gives a test or a spoken label. On the
 * Android host only, for the reason in [CopyResolveTest]'s description.
 */
class CopyTextUiTest : UiTest() {
    @Test
    fun a_composable_draws_each_kind_of_copy_as_resolve_reads_it() =
        runComposeUiTest {
            val nested =
                Copy.Text(
                    Res.string.two_arguments,
                    listOf(
                        Copy.Plural(Res.plurals.apples, 1, listOf(Copy.Number(1))),
                        Copy.Text(Res.string.wrapped, listOf(Copy.Verbatim("%1\$s.txt"))),
                    ),
                )
            setThemedContent {
                Text(Copy.Text(Res.string.plain).text())
                Text(Copy.Plural(Res.plurals.apples, 2, listOf(Copy.Number(2))).text())
                Text(nested.text())
                Text(Copy.Tenths(45).text())
                Text(Copy.Number(3, minDigits = 2).text())
                Text(Copy.Hundredths(125).text())
            }

            onNodeWithText("A plain line.").assertIsDisplayed()
            onNodeWithText("2 apples").assertIsDisplayed()
            onNodeWithText("1 apple, then [%1\$s.txt].").assertIsDisplayed()
            onNodeWithText("4.5").assertIsDisplayed()
            onNodeWithText("03").assertIsDisplayed()
            onNodeWithText("1.25").assertIsDisplayed()
        }
}
