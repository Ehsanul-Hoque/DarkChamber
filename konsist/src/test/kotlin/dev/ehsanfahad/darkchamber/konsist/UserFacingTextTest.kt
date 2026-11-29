package dev.ehsanfahad.darkchamber.konsist

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The scanner behind the no-literal-copy rule, on snippets. Each refused spelling has a case, and so
 * does each thing that must stay quiet — a rule that fires on data or on a comment gets deleted
 * rather than obeyed.
 */
class UserFacingTextTest {
    private fun literals(code: String) = UserFacingText.findings(code).map { it.literal }

    // --- refused: each spelling ---

    @Test
    fun `a literal as a text's first argument is refused`() {
        assertEquals(listOf("\"Delete\""), literals("""Text("Delete")"""))
    }

    @Test
    fun `a literal as a basic text's first argument is refused`() {
        assertEquals(listOf("\"Delete\""), literals("""BasicText("Delete", style = s)"""))
    }

    @Test
    fun `a literal passed by name is refused, for every user-facing name`() {
        val names =
            listOf(
                "text",
                "contentDescription",
                "stateDescription",
                "onClickLabel",
                "onLongClickLabel",
                "placeholder",
                "title",
                "label",
                "localizedReason",
            )
        names.forEach { name ->
            assertEquals(listOf("\"Delete\""), literals("""Thing($name = "Delete")"""), name)
        }
    }

    @Test
    fun `a literal assigned in a semantics block is refused`() {
        val code =
            """
            Modifier.semantics {
                contentDescription = "Play"
                stateDescription = "Paused"
            }
            """.trimIndent()
        assertEquals(listOf("\"Play\"", "\"Paused\""), literals(code))
    }

    @Test
    fun `a literal as an accessibility action's label is refused`() {
        assertEquals(listOf("\"Skip\""), literals("""CustomAccessibilityAction("Skip") { true }"""))
    }

    @Test
    fun `a literal handed to verbatim copy is refused`() {
        // Verbatim passes user content through unread; a literal in it is copy smuggled past the
        // resources.
        assertEquals(listOf("\"Unfiled\""), literals("""Copy.Verbatim("Unfiled")"""))
    }

    @Test
    fun `a literal handed to a platform prompt's builder is refused`() {
        val code =
            """
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock")
                .setSubtitle("Confirm it's you")
                .setDescription("Your vault")
                .setNegativeButtonText("Use passphrase")
            """.trimIndent()
        assertEquals(
            listOf("\"Unlock\"", "\"Confirm it's you\"", "\"Your vault\"", "\"Use passphrase\""),
            literals(code),
        )
    }

    @Test
    fun `a literal anywhere in the argument's expression is refused`() {
        assertEquals(listOf("\"Delete \""), literals("""Text(text = "Delete " + count)"""))
        assertEquals(listOf("\"none\""), literals("""Text(if (empty) "none" else words)"""))
        assertEquals(listOf("\"Delete\""), literals("""Text(text = label ?: "Delete")"""))
    }

    @Test
    fun `a literal on the line after the name is refused`() {
        val code =
            """
            Text(
                text =
                    if (empty) {
                        "Nothing here"
                    } else {
                        words
                    },
            )
            """.trimIndent()
        assertEquals(listOf("\"Nothing here\""), literals(code))
    }

    @Test
    fun `a sentence glued from parts is refused even with no letters of its own`() {
        val dollar = '$'
        assertEquals(1, literals("Text(\"${dollar}label. $dollar{reason()}\")").size)
        assertEquals(1, literals("Text(text = \"$dollar{a} $dollar{b}\")").size)
    }

    @Test
    fun `a literal inside a template inside the argument is refused`() {
        val dollar = '$'
        assertEquals(1, literals("Text(\"$dollar{if (x) \"Delete\" else y}\")").size)
    }

    @Test
    fun `a raw string is refused like any other`() {
        val quotes = "\"\"\""
        assertEquals(listOf("${quotes}Delete$quotes"), literals("Text(${quotes}Delete$quotes)"))
    }

    @Test
    fun `a findings line is where the literal is`() {
        val code = "val a = 1\nval b = 2\nText(\"Delete\")"
        assertEquals(listOf(3), UserFacingText.findings(code).map { it.line })
    }

    // --- allowed ---

    @Test
    fun `a glyph with no letters is not copy`() {
        assertEquals(emptyList(), literals("""Text(text = "✓", style = s)"""))
        assertEquals(emptyList(), literals("""Text(text = "")"""))
    }

    @Test
    fun `an animation's label is a name for the tools, not copy`() {
        val code =
            """
            val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(duration), label = "thumb")
            val open by animateDpAsState(target, label = "apertureOpen")
            Crossfade(targetState = s, label = "unlock-fade") { }
            AnimatedContent(targetState = s, label = "screens") { }
            val t = updateTransition(s, label = "tile")
            val i = rememberInfiniteTransition(label = "pulse")
            """.trimIndent()
        assertEquals(emptyList(), literals(code))
    }

    @Test
    fun `an animation is recognised past a lambda among its arguments`() {
        val code = """val t = updateTransition(s, transitionSpec = { tween() }, label = "tile")"""
        assertEquals(emptyList(), literals(code))
    }

    @Test
    fun `a label inside an animation's lambda is still read`() {
        val code =
            """
            Crossfade(targetState = s, label = "fade") {
                Text(text = "Delete")
            }
            """.trimIndent()
        assertEquals(listOf("\"Delete\""), literals(code))
    }

    @Test
    fun `data literals away from user-facing positions are not findings`() {
        val code =
            """
            private const val PDF_MIME = "application/pdf"
            override fun toString(): String = "Showing(index=${'$'}index)"
            throw IOException("the object is larger than its recorded size")
            @Suppress("TooManyFunctions")
            item(key = "note") { }
            """.trimIndent()
        assertEquals(emptyList(), literals(code))
    }

    @Test
    fun `a comment is not code`() {
        val code =
            """
            // Text("Delete") was the old way
            /* contentDescription = "Play" */
            /**
             * Shows `Text("Delete")`.
             */
            val x = 1 // title = "Albums"
            """.trimIndent()
        assertEquals(emptyList(), literals(code))
    }

    @Test
    fun `a position written inside a string is not a position`() {
        // Read as code, the second line's `Text(` would reach the literal after it, and the third's
        // escaped quotes would end the string early and leave `title =` outside it.
        val code =
            """
            val doc = "Text(\"Delete\") and title = 'Albums'"
            val tip = "use Text(" + words + ", style)"
            val quote = "a \" title = \"Albums\" b"
            """.trimIndent()
        assertEquals(emptyList(), literals(code))
    }

    @Test
    fun `a name that only contains a position's word is not a position`() {
        val code =
            """
            Thing(textStyle = "bold", context = "x", titleCase = "y")
            Textual("Delete")
            titleCase("Delete")
            measurer.measure("A", style)
            """.trimIndent()
        assertEquals(emptyList(), literals(code))
    }

    // --- refused: names our own code gives to text ---

    @Test
    fun `a literal for a name ending in a text word is refused`() {
        val code =
            """
            AlbumNameDialog(confirmLabel = "Rename", savingLabel = "Renaming…")
            BiometricRequest(subtitle = "Confirm it's you", cancelLabel = "Use passphrase")
            val emptyMessage = "Nothing here"
            val shownTitle: String = "Albums"
            """.trimIndent()
        assertEquals(
            listOf(
                "\"Rename\"",
                "\"Renaming…\"",
                "\"Confirm it's you\"",
                "\"Use passphrase\"",
                "\"Nothing here\"",
                "\"Albums\"",
            ),
            literals(code),
        )
    }

    @Test
    fun `a literal as the first argument of a call named for text is refused`() {
        val code =
            """
            CenteredMessage("Opening the vault…", showSpinner = true)
            CenteredNotice("Reading your albums…")
            ClickableText("Open")
            """.trimIndent()
        assertEquals(
            listOf("\"Opening the vault…\"", "\"Reading your albums…\"", "\"Open\""),
            literals(code),
        )
    }

    @Test
    fun `a constant holding words is refused where a position uses it`() {
        val code =
            """
            Text(DISMISS, style = s)
            BiometricRequest(title = PROMPT_TITLE)
            private const val DISMISS = "Dismiss"
            private const val PROMPT_TITLE = "Unlock DarkChamber"
            """.trimIndent()
        assertEquals(
            listOf(UserFacingText.Finding(3, "\"Dismiss\""), UserFacingText.Finding(4, "\"Unlock DarkChamber\"")),
            UserFacingText.findings(code),
        )
    }

    @Test
    fun `a constant no position uses, or one without words, is not a finding`() {
        val code =
            """
            if (mime == PDF_MIME) Text(TICK)
            Text(text = DISMISS_COUNT.toString())
            private const val PDF_MIME = "application/pdf"
            private const val TICK = "✓"
            private const val DISMISS = "Dismiss"
            """.trimIndent()
        assertEquals(emptyList(), literals(code))
    }

    // --- functions that hand back text ---

    private fun returned(code: String) = UserFacingText.textReturnedByFunctions(code).map { it.literal }

    @Test
    fun `a function returning words is found, its literals named`() {
        val code =
            """
            internal fun leaveNoticeText(): String = "Go back again to leave. Leaving locks the vault."
            private fun errorText(e: UnlockError): String? =
                when (e) {
                    UnlockError.Wrong -> "That passphrase didn't work. Try again."
                    UnlockError.Other -> null
                }
            fun label(): String {
                return if (readable) value else "Can't be verified"
            }
            """.trimIndent()
        assertEquals(
            listOf(
                "\"Go back again to leave. Leaving locks the vault.\"",
                "\"That passphrase didn't work. Try again.\"",
                "\"Can't be verified\"",
            ),
            returned(code),
        )
    }

    @Test
    fun `a constant holding words is found where a text-returning function hands it back`() {
        val code =
            """
            fun label(): String = if (readable) value else UNVERIFIABLE
            private const val UNVERIFIABLE = "Can't be verified"
            """.trimIndent()
        assertEquals(
            listOf(UserFacingText.Finding(2, "\"Can't be verified\"")),
            UserFacingText.textReturnedByFunctions(code),
        )
    }

    @Test
    fun `a function returning a key, a description of itself or a line is not found`() {
        val dollar = '$'
        val code =
            """
            override fun toString(): String = "Showing(index=${dollar}index)"
            internal fun nextKey(prefix: String): String = "${dollar}prefix-$dollar{counter++}"
            fun done(): Copy = Copy.Text(Res.string.done)
            fun mime(type: String): Boolean = type == "application/pdf"
            """.trimIndent()
        assertEquals(emptyList(), returned(code))
    }

    @Test
    fun `a function's body ends with the function`() {
        val code =
            """
            fun key(): String = prefix
            val shown = listOf("Delete")
            """.trimIndent()
        assertEquals(emptyList(), returned(code))
    }

    @Test
    fun `an exception's message is not copy`() {
        // `message` alone is what an exception carries to a log; a name for shown text says more
        // (`emptyMessage`).
        val code =
            """
            val message = failed("fstat")
            throw IOException(message = "read failed")
            """.trimIndent()
        assertEquals(emptyList(), literals(code))
    }

    @Test
    fun `a comparison is not an assignment`() {
        assertEquals(emptyList(), literals("""if (text == "Delete") return"""))
    }

    @Test
    fun `the argument ends where the call does`() {
        // The literal after the call belongs to something else.
        assertEquals(emptyList(), literals("""Text(text = words); val key = "entry:unfiled""""))
        assertEquals(emptyList(), literals("""Text(text = words, key = "row")"""))
    }

    // --- words handed to a screen's own composables and types ---

    private fun passed(code: String) = UserFacingText.wordsPassedToCalls(code).map { it.literal }

    @Test
    fun `words passed to a capitalised call, in any argument, are found`() {
        val code =
            """
            PassphraseField(passphrase, { passphrase = it }, "Passphrase")
            DetailRow("Name", item.meta.label())
            IndicatorSlot.Shown(PageIndicator("Page – of –", "Pages loading", ready = false))
            ExplainerCopy("DarkChamber needs the camera.", action = "Allow")
            """.trimIndent()
        assertEquals(
            listOf(
                "\"Passphrase\"",
                "\"Name\"",
                "\"Page – of –\"",
                "\"Pages loading\"",
                "\"DarkChamber needs the camera.\"",
                "\"Allow\"",
            ),
            passed(code),
        )
    }

    @Test
    fun `a constant holding words is found where a capitalised call is given it`() {
        val code =
            """
            PassphraseField(passphrase, onChange, PASSPHRASE)
            private const val PASSPHRASE = "Passphrase"
            """.trimIndent()
        assertEquals(listOf(UserFacingText.Finding(2, "\"Passphrase\"")), UserFacingText.wordsPassedToCalls(code))
    }

    @Test
    fun `annotations, exceptions, patterns and lower-case calls take no copy`() {
        val code =
            """
            @file:Suppress("ktlint:compose:multiple-emitters-check")
            @Suppress("TooManyFunctions")
            throw IOException("a decrypted preview may not be written to disk")
            throw IllegalStateException("no shred wired")
            throw CancellationException("the read was abandoned")
            val space = Regex("\\s+")
            val kinds = listOf("txt", "text")
            MdBlock.Code(lines.joinToString("\n"), language)
            """.trimIndent()
        assertEquals(emptyList(), passed(code))
    }

    @Test
    fun `a literal belongs to the innermost call around it`() {
        val code =
            """
            Outcome.Err(VaultError.Unexpected(IllegalStateException("no shred wired")))
            Slot(PageIndicator(spoken.ifEmpty { "Pages loading" }))
            Row(words.joinToString(" and "))
            """.trimIndent()
        // The exception's message is its own; a lambda's words still reach the call it is passed in;
        // a lower-case call's argument is that call's.
        assertEquals(listOf("\"Pages loading\""), passed(code))
    }

    // --- a format object's functions ---

    @Test
    fun `a function declared to return text is found, whatever kind of text`() {
        val code =
            """
            object GalleryFormat {
                fun done(): String = "Done"
                fun hint(count: Int): CharSequence = words(count)
                internal fun styled(): AnnotatedString = build()
                fun maybe(): String? = null
                fun block(): String {
                    return "Done"
                }
            }
            """.trimIndent()
        assertEquals(listOf(2, 3, 4, 5, 6), UserFacingText.functionsReturningText(code))
    }

    @Test
    fun `a function whose body is a literal is found without a declared type`() {
        assertEquals(listOf(1), UserFacingText.functionsReturningText("""fun done() = "Done""""))
    }

    @Test
    fun `a function returning a line is not found, whatever its parameters take`() {
        val code =
            """
            object GalleryFormat {
                fun done(): Copy = line(Res.string.done)
                fun named(name: String, extra: (String) -> String = { it }): Copy = Copy.Verbatim(name)
                private fun <T : CharSequence> T.helper(): Copy? = null
                fun mime(type: String): Boolean = type == "application/pdf"
            }
            """.trimIndent()
        assertEquals(emptyList(), UserFacingText.functionsReturningText(code))
    }

    @Test
    fun `a function in a comment or a string is not a function`() {
        val code =
            """
            // fun done(): String = "Done"
            val doc = "fun done(): String"
            """.trimIndent()
        assertEquals(emptyList(), UserFacingText.functionsReturningText(code))
    }

    // --- the coverage guard ---

    @Test
    fun `positions are counted whether or not they hold a literal`() {
        val code =
            """
            Text(text = a.text())
            Text(b)
            Modifier.semantics { contentDescription = spoken }
            val alpha by animateFloatAsState(1f, label = "thumb")
            """.trimIndent()
        assertEquals(4, UserFacingText.positions(code))
    }
}
