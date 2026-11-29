package dev.ehsanfahad.darkchamber.core.designsystem

import dev.ehsanfahad.darkchamber.core.testing.resources.Res
import dev.ehsanfahad.darkchamber.core.testing.resources.apples
import dev.ehsanfahad.darkchamber.core.testing.resources.wrapped
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** What a [Copy] is without reading a resource: names, numbers, and what it says of itself. */
class CopyTest {
    @Test
    fun userContentReadsExactlyAsGivenEvenWhenItLooksLikeAFormat() =
        runTest {
            val name = "%2\$s 100% %1\$d.txt"
            assertEquals(name, Copy.Verbatim(name).resolve())
        }

    @Test
    fun numbersReadAsTheNumberFunctionWritesThem() =
        runTest {
            assertEquals("1234567", Copy.Number(1_234_567).resolve())
            assertEquals("05", Copy.Number(5, minDigits = 2).resolve())
            assertEquals("4.5", Copy.Tenths(45).resolve())
        }

    @Test
    fun noCopyCarriesUserContentIntoItsDescription() {
        val name = "holiday-photo.jpg"
        val copies =
            listOf(
                Copy.Verbatim(name),
                Copy.Text(Res.string.wrapped, listOf(Copy.Verbatim(name))),
                Copy.Plural(Res.plurals.apples, 2, listOf(Copy.Verbatim(name))),
            )
        for (copy in copies) {
            assertFalse(copy.toString().contains("holiday"), "a log line must never carry a name: $copy")
        }
    }
}
