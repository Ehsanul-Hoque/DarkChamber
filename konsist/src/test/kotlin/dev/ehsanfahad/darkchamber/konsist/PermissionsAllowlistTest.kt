package dev.ehsanfahad.darkchamber.konsist

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every permission the app's own manifest asks for is on the allowlist (`config/permissions-allowlist.txt`): adding one
 * is a security-review change, so the list and the manifest move together. A library's permission removed with
 * `tools:node="remove"` asks for nothing. Libraries merge in permissions of their own; the built APK is checked for
 * those (`aapt2 dump badging`) before a release.
 */
class PermissionsAllowlistTest {
    private val root: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }

    @Test
    fun `the manifest asks only for allowlisted permissions`() {
        val manifest =
            DocumentBuilderFactory
                .newInstance()
                .apply { isNamespaceAware = true }
                .newDocumentBuilder()
                .parse(File(root, "androidApp/src/main/AndroidManifest.xml"))
                .documentElement
        val uses = manifest.getElementsByTagName("uses-permission")
        val asked =
            (0 until uses.length)
                .map { uses.item(it) as Element }
                .filterNot { it.getAttributeNS(TOOLS, "node") == "remove" }
                .map { it.getAttributeNS(ANDROID, "name") }
        val allowed =
            File(root, "config/permissions-allowlist.txt")
                .readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }

        assertTrue(asked.isNotEmpty(), "the manifest was read")
        assertEquals(emptyList(), asked - allowed.toSet(), "asked for but not allowlisted")
    }

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
        const val TOOLS = "http://schemas.android.com/tools"
    }
}
