package dev.ehsanfahad.darkchamber.core.designsystem

import dev.ehsanfahad.darkchamber.core.testing.resources.Res
import dev.ehsanfahad.darkchamber.core.testing.resources.apples
import dev.ehsanfahad.darkchamber.core.testing.resources.plain
import dev.ehsanfahad.darkchamber.core.testing.resources.wrapped
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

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
            assertEquals("1.25", Copy.Hundredths(125).resolve())
        }

    /**
     * Two copies naming the same line with the same arguments are equal, so a test of a decision —
     * which line a state calls for — can compare lines without reading their words.
     */
    @Test
    fun copiesNamingTheSameLineWithTheSameArgumentsAreEqual() {
        val line = Copy.Text(Res.string.wrapped, listOf(Copy.Verbatim("a")))
        assertEquals(line, Copy.Text(Res.string.wrapped, listOf(Copy.Verbatim("a"))))
        assertEquals(line.hashCode(), Copy.Text(Res.string.wrapped, listOf(Copy.Verbatim("a"))).hashCode())
        assertNotEquals<Copy>(line, Copy.Text(Res.string.wrapped, listOf(Copy.Verbatim("b"))))
        assertNotEquals<Copy>(line, Copy.Text(Res.string.plain, listOf(Copy.Verbatim("a"))))

        val apples = Copy.Plural(Res.plurals.apples, 2, listOf(Copy.Number(2)))
        assertEquals(apples, Copy.Plural(Res.plurals.apples, 2, listOf(Copy.Number(2))))
        assertNotEquals<Copy>(apples, Copy.Plural(Res.plurals.apples, 3, listOf(Copy.Number(2))))

        assertEquals(Copy.Number(5, minDigits = 2), Copy.Number(5, minDigits = 2))
        assertNotEquals<Copy>(Copy.Number(5), Copy.Number(5, minDigits = 2))
        assertEquals(Copy.Tenths(3), Copy.Tenths(3))
        assertNotEquals<Copy>(Copy.Tenths(3), Copy.Number(3))
        assertEquals(Copy.Hundredths(3), Copy.Hundredths(3))
        assertNotEquals<Copy>(Copy.Hundredths(3), Copy.Tenths(3))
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
