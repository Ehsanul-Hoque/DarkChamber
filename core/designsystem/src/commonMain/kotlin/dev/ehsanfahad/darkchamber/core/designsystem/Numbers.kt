package dev.ehsanfahad.darkchamber.core.designsystem

/**
 * The one place a number shown to a user becomes its digits: counts, sizes, times, page numbers.
 * Western digits, no grouping separator — what every screen has always shown. A language with digits
 * of its own changes this object, and no screen.
 *
 * Copy passes numbers as [Copy.Number], [Copy.Tenths] and [Copy.Hundredths] rather than calling this directly, so a
 * sentence's number is written here whether the sentence is drawn or read aloud.
 */
object Numbers {
    /** [value]'s digits, padded with leading zeros to at least [minDigits] (a timer's "05"). */
    fun integer(
        value: Long,
        minDigits: Int = 1,
    ): String = value.toString().padStart(minDigits, '0')

    /** A value held in tenths, written with exactly one decimal: 123 is "12.3", 10 is "1.0". */
    fun tenths(tenths: Long): String = "${tenths / TEN}.${tenths % TEN}"

    /** A value held in hundredths, written with exactly two decimals: 125 is "1.25", 150 is "1.50". */
    fun hundredths(hundredths: Long): String =
        "${hundredths / HUNDRED}.${(hundredths % HUNDRED).toString().padStart(2, '0')}"

    private const val TEN = 10
    private const val HUNDRED = 100
}
