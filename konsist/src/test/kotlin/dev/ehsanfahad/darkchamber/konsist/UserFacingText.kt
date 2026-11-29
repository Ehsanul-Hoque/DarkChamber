package dev.ehsanfahad.darkchamber.konsist

/**
 * Finds text written in Kotlin where a user would read or hear it — the scanner behind the rule that
 * copy lives in each UI module's `strings.xml`.
 *
 * It works on **positions**, not on every literal: production code holds plenty of literals that are
 * data (MIME types, file extensions, list keys, log stages, `toString`s, exception messages), and a
 * rule over all of them would need an allowlist longer than the copy it guards. A position is where a
 * string reaches a reader: a text's first argument, a named argument or assignment a screen or a screen
 * reader shows (`text`, `contentDescription`, `title`, …), an accessibility action's label, a platform
 * prompt's builder, and `Copy.Verbatim` — which passes user content through unread, so a literal in it
 * is copy smuggled past the resources.
 *
 * At a position, a literal is refused when it holds a letter (words), or when it is a template (a
 * sentence glued from parts, which a translator cannot reorder — `"$label. ${reason()}"` has no
 * letters of its own). A literal with neither — a glyph such as a tick drawn under cleared semantics,
 * or an empty string — is not copy. An animation's `label` names the animation for the tools and is
 * never shown, so it is not a position's finding.
 *
 * A small lexer rather than a parse: it blanks comments and the inside of string literals (so a
 * position written inside a string or a comment is not one), then reads each position's argument up
 * to the comma, closing bracket or line end that ends it.
 */
internal object UserFacingText {
    /** A literal at a user-facing position: its 1-based line and the literal as written. */
    data class Finding(
        val line: Int,
        val literal: String,
    )

    /**
     * The literals at user-facing positions in [code] that hold words or are assembled from parts —
     * written there, or held by a constant or value of the file that a position reads.
     */
    fun findings(code: String): List<Finding> {
        val lexed = Lexer(code).apply { run() }
        val arguments =
            positionsIn(lexed.masked)
                .filterNot { it.namesAnAnimation }
                .map { it.argument }
        return wordsReaching(code, lexed, arguments) { it.words || it.assembled }
    }

    /**
     * The words a function declared to return text hands back, as literals in its body or constants it
     * reads. `toString` describes an object for a log and is not read; a template with no words of its
     * own (a key such as `"$prefix-$count"`) is not copy.
     */
    fun textReturnedByFunctions(code: String): List<Finding> {
        val lexed = Lexer(code).apply { run() }
        val bodies =
            textFunctions(lexed.masked)
                .filterNot { it.name == "toString" }
                .map { it.body }
        return wordsReaching(code, lexed, bodies) { it.words }
    }

    /**
     * Words passed to a capitalised call — a composable or a constructor of ours — anywhere in its
     * arguments, written there or held by a value of the file. For a screen's file, where such a call
     * draws or carries what it is given (`DetailRow("Name", …)`, `PassphraseField(…, "Passphrase")`).
     * Annotations, exceptions and errors, and `Regex` take text no reader sees.
     */
    fun wordsPassedToCalls(code: String): List<Finding> {
        val lexed = Lexer(code).apply { run() }
        val masked = lexed.masked
        return wordsReaching(code, lexed, { index -> innermostCallTakesCopy(masked, index) }) { it.words }
    }

    /**
     * True when the innermost call whose parentheses hold [index] is a capitalised one that takes copy.
     * A lambda's braces are walked through: words a lambda returns still reach the call it is passed to.
     */
    private fun innermostCallTakesCopy(
        masked: String,
        index: Int,
    ): Boolean {
        val open = enclosingOpen(masked, index, stopAtBlock = false)
        if (open < 0) return false
        val name = identifierBefore(masked, open)
        val nameStart = masked.lastIndexOf(name, open)
        val annotated = ANNOTATED.containsMatchIn(masked.substring(maxOf(0, nameStart - ANNOTATION_REACH), nameStart))
        return CAPITALISED.matches(name) && !TAKES_NO_COPY.matches(name) && !annotated
    }

    /** The literals inside [ranges], and those held by a value of the file whose name a range reads. */
    private fun wordsReaching(
        code: String,
        lexed: Lexer,
        ranges: List<IntRange>,
        counts: (Literal) -> Boolean,
    ): List<Finding> = wordsReaching(code, lexed, { index -> ranges.any { index in it } }, counts)

    /**
     * The literals at an index [reaches] accepts, and those held by a value of the file whose name
     * appears at such an index.
     */
    private fun wordsReaching(
        code: String,
        lexed: Lexer,
        reaches: (Int) -> Boolean,
        counts: (Literal) -> Boolean,
    ): List<Finding> {
        val direct = lexed.literals.filter { reaches(it.start) }
        val held =
            HOLDS_A_LITERAL.findAll(lexed.masked).mapNotNull { match ->
                val quote = match.range.last
                val literal = lexed.literals.firstOrNull { it.start == quote } ?: return@mapNotNull null
                val name = Regex("""(?<![A-Za-z0-9_])${match.groupValues[1]}(?![A-Za-z0-9_])""")
                literal.takeIf { name.findAll(lexed.masked).any { use -> reaches(use.range.first) } }
            }
        return (direct + held)
            .filter(counts)
            .distinctBy { it.start }
            .sortedBy { it.start }
            .map { Finding(lineOf(code, it.start), code.substring(it.start, it.end)) }
    }

    private class TextFunction(
        val name: String,
        val line: Int,
        val body: IntRange,
    )

    /** Functions declared to return `String`, `CharSequence` or `AnnotatedString`, or whose body is a literal. */
    private fun textFunctions(masked: String): List<TextFunction> =
        FUN
            .findAll(masked)
            .mapNotNull { match ->
                val open = masked.indexOf('(', match.range.last)
                if (open < 0) return@mapNotNull null
                val close = closing(masked, open)
                val after = masked.substring(close + 1)
                val returnsText = RETURNS_TEXT.matchesAt(after, 0) || BODY_IS_A_LITERAL.matchesAt(after, 0)
                if (!returnsText) return@mapNotNull null
                TextFunction(
                    identifierBefore(masked, open),
                    lineOf(masked, match.range.first),
                    bodyAfter(
                        masked,
                        close + 1,
                    ),
                )
            }.toList()

    /** A function's body: the block after its signature, or the expression after its `=`. */
    private fun bodyAfter(
        masked: String,
        from: Int,
    ): IntRange {
        var i = from
        while (i < masked.length && masked[i] != '=' && masked[i] != '{') i++
        return when {
            i >= masked.length -> IntRange.EMPTY
            masked[i] == '=' -> i + 1 until argumentEnd(masked, i + 1)
            else -> i..closing(masked, i)
        }
    }

    /** How many user-facing positions [code] has, literal or not — the scan's own coverage guard. */
    fun positions(code: String): Int = positionsIn(Lexer(code).apply { run() }.masked).size

    /**
     * The lines of functions in [code] that hand back text rather than `Copy`: a declared `String`,
     * `CharSequence` or `AnnotatedString` return, or a body that is a string literal. For a format
     * object's file, where every function decides which line a user reads and returns it unresolved.
     */
    fun functionsReturningText(code: String): List<Int> =
        textFunctions(Lexer(code).apply { run() }.masked).map { it.line }

    /** The index of the bracket closing the one at [open] (a parenthesis or a brace), or the last index. */
    private fun closing(
        masked: String,
        open: Int,
    ): Int {
        val opener = masked[open]
        val closer = CLOSERS[OPENERS.indexOf(opener)]
        var depth = 0
        for (i in open until masked.length) {
            when (masked[i]) {
                opener -> depth++
                closer -> if (--depth == 0) return i
            }
        }
        return masked.length - 1
    }

    private class Position(
        val argument: IntRange,
        val namesAnAnimation: Boolean,
    )

    private fun positionsIn(masked: String): List<Position> {
        val named =
            NAMED.findAll(masked).map { match ->
                val start = match.range.last + 1
                Position(
                    argument = start until argumentEnd(masked, start),
                    namesAnAnimation =
                        match.groupValues[1] == "label" &&
                            ANIMATION.matches(enclosingCallee(masked, match.range.first)),
                )
            }
        val positional =
            POSITIONAL
                .findAll(masked)
                .map { it.range.last + 1 }
                // `Text(text = …)` is the named position, read once there.
                .filterNot { NAMED_ARGUMENT.matchesAt(masked, skipBlanks(masked, it)) }
                .map { start -> Position(start until argumentEnd(masked, start), namesAnAnimation = false) }
        return (named + positional).toList()
    }

    /**
     * Where an argument starting at [start] ends: a comma, a closing bracket or `;` at its own depth,
     * or a line end that does not continue the expression.
     */
    private fun argumentEnd(
        masked: String,
        start: Int,
    ): Int {
        var depth = 0
        var i = start
        while (i < masked.length && !(depth == 0 && endsAnArgument(masked, start, i))) {
            when (masked[i]) {
                in OPENERS -> depth++
                in CLOSERS -> depth--
            }
            i++
        }
        return i
    }

    /** True when the character at [i], read at the argument's own depth, ends the argument begun at [start]. */
    private fun endsAnArgument(
        masked: String,
        start: Int,
        i: Int,
    ): Boolean {
        val c = masked[i]
        return c in CLOSERS || c == ',' || c == ';' || (c == '\n' && !continuesAfter(masked, start, i))
    }

    /** True when the expression begun at [start] carries on past the line end at [newline]. */
    private fun continuesAfter(
        masked: String,
        start: Int,
        newline: Int,
    ): Boolean {
        val before = masked.substring(start, newline).trimEnd()
        val after = masked.substring(newline + 1).trimStart()
        return before.isBlank() ||
            before.last() in CONTINUES_A_LINE ||
            before.endsWith("else") ||
            before.endsWith("->") ||
            CONTINUES_FROM_ABOVE.any { after.startsWith(it) }
    }

    /** The name of the call whose parentheses enclose [index], or "" when a block or the file does. */
    private fun enclosingCallee(
        masked: String,
        index: Int,
    ): String =
        enclosingOpen(masked, index, stopAtBlock = true).let {
            if (it <
                0
            ) {
                ""
            } else {
                identifierBefore(masked, it)
            }
        }

    /**
     * The parenthesis that encloses [index], or -1. With [stopAtBlock] a block or lambda around [index]
     * ends the search (its statements are not the call's arguments); without it the search walks
     * through braces, so words a lambda returns are found in the call the lambda is passed to.
     */
    private fun enclosingOpen(
        masked: String,
        index: Int,
        stopAtBlock: Boolean,
    ): Int {
        var parentheses = 0
        var braces = 0
        var i = index - 1
        var found = -1
        var inBlock = false
        while (i >= 0 && found < 0 && !inBlock) {
            when (masked[i]) {
                ')' -> parentheses++
                '(' -> if (parentheses == 0) found = i else parentheses--
                '}' -> braces++
                '{' -> if (braces > 0) braces-- else inBlock = stopAtBlock
            }
            i--
        }
        return found
    }

    private fun identifierBefore(
        masked: String,
        index: Int,
    ): String {
        var end = index
        while (end > 0 && masked[end - 1].isWhitespace()) end--
        var start = end
        while (start > 0 && (masked[start - 1].isLetterOrDigit() || masked[start - 1] == '_')) start--
        return masked.substring(start, end)
    }

    private fun skipBlanks(
        masked: String,
        from: Int,
    ): Int {
        var i = from
        while (i < masked.length && masked[i].isWhitespace()) i++
        return i
    }

    private fun lineOf(
        code: String,
        index: Int,
    ): Int = 1 + code.substring(0, index).count { it == '\n' }

    private class Literal(
        val start: Int,
        val end: Int,
        val words: Boolean,
        val assembled: Boolean,
    )

    /** What a literal holds, gathered across the templates nested inside it. */
    private class Holds {
        var words = false
        var assembled = false
    }

    private class Lexer(
        private val code: String,
    ) {
        private val chars = code.toCharArray()
        val literals = mutableListOf<Literal>()
        val masked: String get() = String(chars)

        fun run() {
            code(0, inside = null)
        }

        /**
         * Reads code from [start]. Inside a template ([inside] set) it stops after the brace closing
         * the template and hands what nested strings hold to the enclosing literal.
         */
        private fun code(
            start: Int,
            inside: Holds?,
        ): Int {
            var depth = 0
            var i = start
            while (i < code.length) {
                val c = code[i]
                i =
                    when {
                        code.startsWith("//", i) -> {
                            blankUntil(i, lineEnd(i))
                        }

                        code.startsWith("/*", i) -> {
                            blankUntil(i, blockCommentEnd(i))
                        }

                        code.startsWith(RAW_QUOTE, i) -> {
                            string(i, raw = true, inside)
                        }

                        c == '"' -> {
                            string(i, raw = false, inside)
                        }

                        c == '\'' -> {
                            charLiteralEnd(i)
                        }

                        inside != null && c == '{' -> {
                            depth++
                            i + 1
                        }

                        inside != null && c == '}' -> {
                            if (depth == 0) return i + 1
                            depth--
                            i + 1
                        }

                        else -> {
                            i + 1
                        }
                    }
            }
            return code.length
        }

        private fun string(
            start: Int,
            raw: Boolean,
            inside: Holds?,
        ): Int {
            val holds = inside ?: Holds()
            val open = if (raw) RAW_QUOTE.length else 1
            var i = start + open
            var close = closeAt(i, raw)
            while (close == null && i < code.length) {
                i = stepThrough(i, raw, holds)
                close = closeAt(i, raw)
            }
            val (contentEnd, end) = close ?: (code.length to code.length)
            blankUntil(start + open, contentEnd)
            if (inside == null) literals += Literal(start, end, holds.words, holds.assembled)
            return end
        }

        /**
         * Where a string closes when it closes at [i]: the end of its content and the index after its
         * closing quotes, or null. An ordinary string also ends at a line end (an unclosed one in
         * broken code); in a raw string, quotes before the closing three belong to the content.
         */
        private fun closeAt(
            i: Int,
            raw: Boolean,
        ): Pair<Int, Int>? {
            val c = code.getOrNull(i)
            return when {
                raw && code.startsWith(RAW_QUOTE, i) -> {
                    var after = i + RAW_QUOTE.length
                    while (after < code.length && code[after] == '"') after++
                    after - RAW_QUOTE.length to after
                }

                !raw && c == '"' -> {
                    i to i + 1
                }

                !raw && c == '\n' -> {
                    i to i
                }

                else -> {
                    null
                }
            }
        }

        /** Reads one step of a string's content at [i] — a character, an escape or a template — noting what it holds. */
        private fun stepThrough(
            i: Int,
            raw: Boolean,
            holds: Holds,
        ): Int {
            val c = code[i]
            val next = code.getOrNull(i + 1)
            return when {
                !raw && c == '\\' -> {
                    i + 2
                }

                c == '$' && next == '{' -> {
                    holds.assembled = true
                    code(i + 2, holds)
                }

                c == '$' && next != null && (next.isLetter() || next == '_') -> {
                    holds.assembled = true
                    identifierEnd(i + 1)
                }

                else -> {
                    if (c.isLetter()) holds.words = true
                    i + 1
                }
            }
        }

        private fun identifierEnd(from: Int): Int {
            var i = from
            while (i < code.length && (code[i].isLetterOrDigit() || code[i] == '_')) i++
            return i
        }

        private fun charLiteralEnd(start: Int): Int {
            var i = start + 1
            if (code.getOrNull(i) == '\\') i++
            i++
            while (i < code.length && code[i] != '\'' && code[i] != '\n') i++
            return minOf(i + 1, code.length)
        }

        private fun lineEnd(from: Int): Int = code.indexOf('\n', from).let { if (it < 0) code.length else it }

        /** Kotlin block comments nest. */
        private fun blockCommentEnd(start: Int): Int {
            var depth = 0
            var i = start
            while (i < code.length) {
                when {
                    code.startsWith("/*", i) -> {
                        depth++
                        i += 2
                    }

                    code.startsWith("*/", i) -> {
                        depth--
                        i += 2
                        if (depth == 0) return i
                    }

                    else -> {
                        i++
                    }
                }
            }
            return code.length
        }

        /** Blanks [from, until) but keeps line ends, so lines still count. Returns [until]. */
        private fun blankUntil(
            from: Int,
            until: Int,
        ): Int {
            for (k in from until until) if (chars[k] != '\n') chars[k] = ' '
            return until
        }
    }

    private const val RAW_QUOTE = "\"\"\""
    private const val OPENERS = "([{"
    private const val CLOSERS = ")]}"
    private const val CONTINUES_A_LINE = "=+-*/(,&|?:."
    private val CONTINUES_FROM_ABOVE = listOf(".", "?.", "?:", "+", "*", "/", "&&", "||", "else", "->")

    /**
     * A named argument, assignment or value a reader sees: one of the platform's names (`text`,
     * `contentDescription`, `onClickLabel`, …) or one of ours named for text the same way (`confirmLabel`,
     * `emptyMessage`, `cancelLabel`). A declared type may sit between the name and the `=`; `==` is a
     * comparison, not one. A bare `message` is left out: it is what an exception carries to a log.
     */
    private val NAMED =
        Regex(
            """(?<![A-Za-z0-9_])((?:text|label|title|subtitle|description|caption|hint|notice|placeholder)|""" +
                """[a-z][A-Za-z0-9_]*(?:Text|Label|Title|Subtitle|Message|Description|Caption|Hint|Notice|""" +
                """Placeholder|Reason))(?:\s*:\s*[A-Za-z0-9_.<>?]+)?\s*=(?!=)""",
        )

    /**
     * Calls whose first positional argument a reader sees: the platform's texts, an accessibility
     * action, `Copy.Verbatim`, a platform prompt's builder, and any composable or type of ours named
     * for text (`CenteredMessage`, `CenteredNotice`).
     */
    private val POSITIONAL =
        Regex(
            """(?<![A-Za-z0-9_])(Text|BasicText|CustomAccessibilityAction|Verbatim|""" +
                """setTitle|setSubtitle|setDescription|setNegativeButtonText|""" +
                """[A-Z][A-Za-z0-9_]*(?:Text|Message|Notice|Label|Title|Caption|Hint))\s*\(""",
        )

    /** The name of a composable or a type. */
    private val CAPITALISED = Regex("""[A-Z][A-Za-z0-9_]*""")

    /** Calls whose text no reader sees: exceptions and errors carry it to a log, a pattern is code. */
    private val TAKES_NO_COPY = Regex("""[A-Za-z0-9_]*(Exception|Error)|Regex""")

    /** An annotation's `@` (with a use-site target such as `@file:`) just before a call's name. */
    private val ANNOTATED = Regex("""@(?:[a-z]+:)?$""")
    private const val ANNOTATION_REACH = 12

    /** A value or constant initialised with a literal; the quote is the match's last character. */
    private val HOLDS_A_LITERAL =
        Regex("""(?<![A-Za-z0-9_])va[lr]\s+([A-Za-z_][A-Za-z0-9_]*)\s*(?::\s*String\??\s*)?=\s*"""")

    private val NAMED_ARGUMENT = Regex("""[A-Za-z_][A-Za-z0-9_]*\s*=(?!=)""")

    private val FUN = Regex("""(?<![A-Za-z0-9_])fun\s""")
    private val RETURNS_TEXT = Regex("""\s*:\s*(String|CharSequence|AnnotatedString)(?![A-Za-z0-9_])""")
    private val BODY_IS_A_LITERAL = Regex("""\s*=\s*"""")

    /** Calls whose `label` names an animation for the tools; it is never shown. */
    private val ANIMATION =
        Regex(
            """animate[A-Za-z0-9_]*|Crossfade|AnimatedContent|AnimatedVisibility|updateTransition|""" +
                """rememberInfiniteTransition|rememberTransition""",
        )
}
