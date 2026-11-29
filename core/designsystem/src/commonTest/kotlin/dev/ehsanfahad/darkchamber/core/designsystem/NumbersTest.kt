package dev.ehsanfahad.darkchamber.core.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals

/** The digits every count, size and time on screen is written with. */
class NumbersTest {
    @Test
    fun aWholeNumberIsItsDigitsWithNoGrouping() {
        assertEquals("0", Numbers.integer(0))
        assertEquals("7", Numbers.integer(7))
        assertEquals("1234567", Numbers.integer(1_234_567))
    }

    @Test
    fun aMinimumWidthPadsWithZerosAndNeverCuts() {
        assertEquals("05", Numbers.integer(5, minDigits = 2))
        assertEquals("00", Numbers.integer(0, minDigits = 2))
        assertEquals("59", Numbers.integer(59, minDigits = 2))
        assertEquals("123", Numbers.integer(123, minDigits = 2))
    }

    @Test
    fun tenthsShowOneDecimalAlways() {
        assertEquals("0.0", Numbers.tenths(0))
        assertEquals("0.7", Numbers.tenths(7))
        assertEquals("1.0", Numbers.tenths(10))
        assertEquals("12.3", Numbers.tenths(123))
        assertEquals("1023.9", Numbers.tenths(10_239))
    }

    @Test
    fun hundredthsShowTwoDecimalsAlways() {
        assertEquals("0.00", Numbers.hundredths(0))
        assertEquals("0.05", Numbers.hundredths(5))
        assertEquals("1.25", Numbers.hundredths(125))
        assertEquals("1.50", Numbers.hundredths(150))
        assertEquals("12.34", Numbers.hundredths(1_234))
    }
}
