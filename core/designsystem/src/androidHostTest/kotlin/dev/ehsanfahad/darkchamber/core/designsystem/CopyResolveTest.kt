package dev.ehsanfahad.darkchamber.core.designsystem

import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import dev.ehsanfahad.darkchamber.core.testing.resources.Res
import dev.ehsanfahad.darkchamber.core.testing.resources.apples
import dev.ehsanfahad.darkchamber.core.testing.resources.plain
import dev.ehsanfahad.darkchamber.core.testing.resources.reordered
import dev.ehsanfahad.darkchamber.core.testing.resources.two_arguments
import dev.ehsanfahad.darkchamber.core.testing.resources.wrapped
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What a [Copy] built on resources reads as, resolved outside a composition — the way copy tests and
 * non-composable callers read it.
 *
 * On the Android host only: the strings are fixtures in `:core:testing`, and an iOS test bundle carries
 * only its own module's resources. The iOS side of the same code runs in every UI module's copy tests,
 * against that module's own strings. What needs no resource is in [CopyTest], on both platforms.
 */
class CopyResolveTest : ResourceTest() {
    @Test
    fun aStringReadsAsItsResource() =
        runTest {
            assertEquals("A plain line.", Copy.Text(Res.string.plain).resolve())
        }

    @Test
    fun argumentsFillTheirNumberedPlaces() =
        runTest {
            val copy = Copy.Text(Res.string.two_arguments, listOf(Copy.Verbatim("first"), Copy.Verbatim("second")))
            assertEquals("first, then second.", copy.resolve())
        }

    @Test
    fun aSentenceMayPlaceItsArgumentsInAnotherOrder() =
        runTest {
            val copy = Copy.Text(Res.string.reordered, listOf(Copy.Verbatim("first"), Copy.Verbatim("second")))
            assertEquals("second before first.", copy.resolve())
        }

    @Test
    fun aPluralTakesTheFormItsCountCallsFor() =
        runTest {
            fun apples(n: Int) = Copy.Plural(Res.plurals.apples, n, listOf(Copy.Number(n.toLong())))
            assertEquals("1 apple", apples(1).resolve())
            assertEquals("2 apples", apples(2).resolve())
            assertEquals("21 apples", apples(21).resolve())
            // English reads zero with the "other" form.
            assertEquals("0 apples", apples(0).resolve())
        }

    @Test
    fun aSentenceMayHoldAnotherAsAnArgument() =
        runTest {
            val inner = Copy.Plural(Res.plurals.apples, 3, listOf(Copy.Number(3)))
            val copy =
                Copy.Text(
                    Res.string.two_arguments,
                    listOf(inner, Copy.Text(Res.string.wrapped, listOf(Copy.Verbatim("x")))),
                )
            assertEquals("3 apples, then [x].", copy.resolve())
        }

    @Test
    fun userContentIsPassedThroughAndNeverReadAsAFormat() =
        runTest {
            // A file may be named anything, including a format specifier or a resource's own words.
            val name = "%2\$s 100% %1\$d.txt"
            val copy = Copy.Text(Res.string.two_arguments, listOf(Copy.Verbatim(name), Copy.Verbatim("second")))
            assertEquals("$name, then second.", copy.resolve())
        }

    @Test
    fun numbersAreWrittenByTheNumberFunction() =
        runTest {
            val copy =
                Copy.Text(
                    Res.string.two_arguments,
                    listOf(Copy.Number(7, minDigits = 2), Copy.Tenths(123)),
                )
            assertEquals("07, then 12.3.", copy.resolve())
        }
}
