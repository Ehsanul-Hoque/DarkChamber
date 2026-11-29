package dev.ehsanfahad.darkchamber.core.designsystem

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A line of user-facing text, named rather than written: which resource it is and what goes into it.
 * Format functions decide **which** line a state calls for and return it as a [Copy]; the words live
 * in each UI module's `composeResources/values/strings.xml`, so a translation changes files, not code.
 *
 * Resolved at the edge: a screen draws it with [text], and anything outside a composition — a spoken
 * label, a platform prompt, a test — reads it with [resolve]. Both give the same words.
 *
 * Arguments are themselves [Copy], so a sentence can hold another sentence, a count, or a name.
 * Two copies naming the same line with the same arguments are equal, so a test of a decision can
 * compare lines without reading their words. Nothing here is ever logged: each `toString` is written
 * out to name the resource and never the words or a name in them.
 */
sealed interface Copy {
    /** A string resource, its `%1$s`, `%2$s`, … filled by [args] in their numbered places. */
    data class Text(
        val resource: StringResource,
        val args: List<Copy> = emptyList(),
    ) : Copy {
        override fun toString(): String = "Text(${resource.key}, ${args.size} args)"
    }

    /**
     * A plural resource: [count] picks the form by the language's rules, [args] fill it (usually
     * [Number] of the same count). Only for a sentence that prints its number and reads the same for
     * every count. "This file" against "these 3 files", or a sentence of its own for zero, is a choice
     * between separate [Text] lines made in Kotlin — a plural's "one" form is not "exactly one" in
     * every language.
     */
    data class Plural(
        val resource: PluralStringResource,
        val count: Int,
        val args: List<Copy> = emptyList(),
    ) : Copy {
        override fun toString(): String = "Plural(${resource.key}, ${args.size} args)"
    }

    /**
     * Text that is not ours to translate — an album's or a file's name, a page's address — shown
     * exactly as it is. Its characters are never read as a format, even when they look like one.
     */
    data class Verbatim(
        val text: String,
    ) : Copy {
        override fun toString(): String = "Verbatim(${text.length} chars)"
    }

    /** A whole number, written by [Numbers.integer] with at least [minDigits] digits. */
    data class Number(
        val value: Long,
        val minDigits: Int = 1,
    ) : Copy {
        override fun toString(): String = "Number"
    }

    /** A value held in tenths, written with one decimal by [Numbers.tenths]. */
    data class Tenths(
        val tenths: Long,
    ) : Copy {
        override fun toString(): String = "Tenths"
    }

    /** A value held in hundredths, written with two decimals by [Numbers.hundredths]. */
    data class Hundredths(
        val hundredths: Long,
    ) : Copy {
        override fun toString(): String = "Hundredths"
    }
}

/** The words of this copy, read outside a composition. */
suspend fun Copy.resolve(): String =
    when (this) {
        is Copy.Text -> getString(resource, *args.map { it.resolve() }.toTypedArray())
        is Copy.Plural -> getPluralString(resource, count, *args.map { it.resolve() }.toTypedArray())
        is Copy.Verbatim -> text
        is Copy.Number -> Numbers.integer(value, minDigits)
        is Copy.Tenths -> Numbers.tenths(tenths)
        is Copy.Hundredths -> Numbers.hundredths(hundredths)
    }

/** The words of this copy, for a composable to draw. */
@Composable
fun Copy.text(): String =
    when (this) {
        is Copy.Text -> stringResource(resource, *args.map { it.text() }.toTypedArray())
        is Copy.Plural -> pluralStringResource(resource, count, *args.map { it.text() }.toTypedArray())
        is Copy.Verbatim -> text
        is Copy.Number -> Numbers.integer(value, minDigits)
        is Copy.Tenths -> Numbers.tenths(tenths)
        is Copy.Hundredths -> Numbers.hundredths(hundredths)
    }
