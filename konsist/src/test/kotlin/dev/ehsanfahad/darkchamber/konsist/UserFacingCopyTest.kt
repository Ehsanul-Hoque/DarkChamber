package dev.ehsanfahad.darkchamber.konsist

import dev.ehsanfahad.darkchamber.konsist.ProjectSources.codeOf
import dev.ehsanfahad.darkchamber.konsist.ProjectSources.productionFiles
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Copy lives in each UI module's `strings.xml`, so a translation is a new resource file and no Kotlin
 * change. Format objects decide which line a user reads and return it as `Copy`; screens resolve it
 * where they draw. These rules refuse the two ways text slips back into Kotlin: a literal where a user
 * reads or hears it, and a format function handing back text instead of a line.
 *
 * Every production module is read, not only the ones that draw: the biometric prompt's words once sat
 * in the cryptography module, built into a request the app only passed along.
 */
class UserFacingCopyTest {
    @Test
    fun `no user-facing text is written as a literal in production code`() {
        val violations =
            productionFiles.flatMap { file ->
                UserFacingText.findings(file.text).map { "${file.projectPath}:${it.line}: ${it.literal}" }
            }

        assertTrue(
            violations.isEmpty(),
            buildString {
                appendLine(
                    "Text a user reads or hears is written as a literal, or glued from parts in a template. " +
                        "Put the sentence in the module's composeResources/values/strings.xml, with arguments " +
                        "for anything that varies, return it as Copy from the screen's format object, and " +
                        "resolve it with text() or resolve() where it is drawn or spoken.",
                )
                violations.forEach { appendLine("  $it") }
            },
        )
    }

    @Test
    fun `no function in a module that draws hands back words written in Kotlin`() {
        // The shape the position rule cannot see: a sentence returned from a helper the screen then
        // draws (`fun leaveNoticeText(): String = "…"`, an error's line picked in a `when`, a
        // "can't be verified" label behind a constant).
        val violations =
            productionFiles
                .filter { file -> DRAWING_MODULES.any { file.projectPath.startsWith("/$it/") } }
                .filterNot { file -> TEXT_THAT_IS_DATA.keys.any { file.projectPath.endsWith(it) } }
                .flatMap { file ->
                    UserFacingText.textReturnedByFunctions(file.text).map {
                        "${file.projectPath}:${it.line}: ${it.literal}"
                    }
                }

        assertTrue(
            violations.isEmpty(),
            buildString {
                appendLine(
                    "A function returns words written in Kotlin. If a user reads or hears them, put them in " +
                        "the module's strings.xml and return Copy from the screen's format object. If they are " +
                        "data no one reads as copy, add the file to TEXT_THAT_IS_DATA with the reason.",
                )
                violations.forEach { appendLine("  $it") }
            },
        )
    }

    @Test
    fun `no screen hands words written in Kotlin to its own composables and types`() {
        // The shape the named positions cannot see: a screen's own composable or type given the words
        // positionally or under a name of its own (`PassphraseField(…, "Passphrase")`,
        // `DetailRow("Name", …)`, `ExplainerCopy("…", action = "Allow")`). Read in the screens'
        // packages only, where a capitalised call draws or carries what it is given; elsewhere such
        // calls take data (a path, an intent, a type's name).
        val violations =
            productionFiles
                .filter { file -> SCREEN_PACKAGES.any { file.projectPath.contains(it) } }
                .flatMap { file ->
                    UserFacingText.wordsPassedToCalls(file.text).map { "${file.projectPath}:${it.line}: ${it.literal}" }
                }

        assertTrue(
            violations.isEmpty(),
            buildString {
                appendLine(
                    "A screen passes words written in Kotlin to a composable or type. Put them in the " +
                        "module's strings.xml, return them as Copy from the screen's format object, and pass " +
                        "the Copy (or its resolved text) instead.",
                )
                violations.forEach { appendLine("  $it") }
            },
        )
    }

    @Test
    fun `a format object's functions return lines, not text`() {
        // Only where screens are drawn: elsewhere a `…Format` object is a file format (the vault's
        // container codec), whose functions may return text that no one reads as copy.
        val formatFiles =
            productionFiles
                .filter { file -> DRAWING_MODULES.any { file.projectPath.startsWith("/$it/") } }
                .filter { DECLARES_A_FORMAT_OBJECT.containsMatchIn(codeOf(it)) }
        assertTrue(
            formatFiles.size >= MIN_FORMAT_OBJECTS,
            "the rule found ${formatFiles.size} format objects to check — have they moved or been renamed?",
        )

        val violations =
            formatFiles.flatMap { file ->
                UserFacingText.functionsReturningText(file.text).map { "${file.projectPath}:$it" }
            }

        assertTrue(
            violations.isEmpty(),
            buildString {
                appendLine(
                    "A format object's function returns text instead of Copy. Its words belong in the " +
                        "module's strings.xml; return the line as Copy and let the caller resolve it.",
                )
                violations.forEach { appendLine("  $it") }
            },
        )
    }

    @Test
    fun `the copy scan reaches the screens`() {
        // The rules above are absence assertions: a scanner that recognised no position would pass
        // them while reading nothing.
        val positions = productionFiles.sumOf { UserFacingText.positions(it.text) }
        assertTrue(
            positions >= MIN_POSITIONS,
            "the copy scan found only $positions user-facing positions — the scanner looks broken.",
        )
    }

    private companion object {
        /** `object GalleryFormat`, `internal object AppFormat`, … */
        val DECLARES_A_FORMAT_OBJECT = Regex("""(?<![A-Za-z0-9_])object\s+[A-Za-z0-9_]*Format(?![A-Za-z0-9_])""")

        /** The packages that hold screens, their format objects and what they draw. */
        val SCREEN_PACKAGES = listOf("/ui/", "/presentation/")

        /** The modules with screens, and the launcher that hosts them. */
        val DRAWING_MODULES = listOf("app", "androidApp", "core/designsystem", "feature")

        /** Files whose functions return text that is data, never copy, each with the reason. */
        val TEXT_THAT_IS_DATA =
            mapOf(
                "/app/picker/IosPickedFile.kt" to "file extensions mapped to MIME types",
                "/app/export/ExportPick.kt" to
                    "the MIME type a document is created with when the vault never learnt one",
                "/app/share/ShareChooser.kt" to
                    "the MIME type a shared copy is offered as when its stored one is unreadable",
                "/feature/camera/domain/PhotoName.kt" to
                    "the names a photo or clip is stored under, which must not depend on the device's language",
                "/feature/camera/domain/PhotoName.android.kt" to "the stored name's date pattern",
                "/feature/camera/domain/PhotoName.ios.kt" to "the stored name's date pattern and its fixed locale",
            )

        /** `AppFormat`, `CameraFormat`, `GalleryFormat` and `ViewerFormat` when the rule was written. */
        const val MIN_FORMAT_OBJECTS = 4

        /** 443 when the rule was written; well short of it means the scanner stopped recognising them. */
        const val MIN_POSITIONS = 350
    }
}
