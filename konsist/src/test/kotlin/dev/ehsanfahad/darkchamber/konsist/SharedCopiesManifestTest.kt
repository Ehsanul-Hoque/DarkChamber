package dev.ehsanfahad.darkchamber.konsist

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What the app's manifest opens for the shared copies. The one place another app may read a file of ours, the
 * `FileProvider` serving a share's copies, must serve the shared copies' folder and nothing else — objects,
 * thumbnails, keys, the catalog and `tmp/` sit beside it in the same vault folder — and only through a grant made for
 * one hand-off. The receiver the deletion's alarm and the notification's Delete now arrive at must be reachable by
 * nothing else. Read from the files the build packages.
 */
class SharedCopiesManifestTest {
    private val root: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }

    private fun xml(path: String): Element =
        DocumentBuilderFactory
            .newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File(root, path))
            .documentElement

    private fun Element.children(): List<Element> =
        (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()

    private fun Element.android(name: String): String = getAttributeNS(ANDROID, name)

    /** The paths file names one place: the shared copies' folder under the app's files, where the vault folder is. */
    @Test
    fun `the provider serves the shared copies' folder and nothing else`() {
        val paths = xml("androidApp/src/main/res/xml/shared_copies.xml")

        assertEquals("paths", paths.tagName)
        val served = paths.children().map { "${it.tagName} ${it.getAttribute("path")}" }
        assertEquals(listOf("files-path vault/shared/"), served)
    }

    /**
     * The one provider the app's own manifest declares: not exported, granting per hand-off, over that paths file, at
     * the authority the sheet asks for. (Libraries merge in providers of their own; none of them serves files.)
     */
    @Test
    fun `the app's own provider is the shared copies' one, reached by grant alone`() {
        val manifest = xml("androidApp/src/main/AndroidManifest.xml")
        val providers = manifest.getElementsByTagName("provider")

        assertEquals(1, providers.length, "one provider declared by the app")
        val provider = providers.item(0) as Element
        assertEquals("androidx.core.content.FileProvider", provider.android("name"))
        assertEquals("false", provider.android("exported"))
        assertEquals("true", provider.android("grantUriPermissions"))
        val meta = provider.children().single()
        assertEquals("android.support.FILE_PROVIDER_PATHS", meta.android("name"))
        assertEquals("@xml/shared_copies", meta.android("resource"))

        val sheet = File(root, "app/src/androidMain/kotlin/dev/ehsanfahad/darkchamber/app/share/AndroidShareSheet.kt")
        val suffix = Regex("""AUTHORITY_SUFFIX = "([^"]+)"""").find(sheet.readText())?.groupValues?.get(1)
        assertEquals("\${applicationId}$suffix", provider.android("authorities"), "the authority the sheet asks for")
    }

    /**
     * The one receiver the app's own manifest declares is where the deletion's alarm and the notification's Delete now
     * arrive: not exported, so no other app can make the app read or delete anything. (Libraries merge in receivers of
     * their own.)
     */
    @Test
    fun `the shared copies' receiver is reachable by the app's own alarm and notification alone`() {
        val manifest = xml("androidApp/src/main/AndroidManifest.xml")
        val receivers = manifest.getElementsByTagName("receiver")

        assertEquals(1, receivers.length, "one receiver declared by the app")
        val receiver = receivers.item(0) as Element
        assertEquals("dev.ehsanfahad.darkchamber.app.share.SharedCopiesReceiver", receiver.android("name"))
        assertEquals("false", receiver.android("exported"))
        assertEquals(0, receiver.children().size, "no intent filter: the alarm and the notification name it directly")
    }

    /**
     * The app's own manifest declares no service: a service is work that goes on once the app is left, and the only
     * such work is the deletion the alarm starts through the receiver above. (Libraries merge in services of their
     * own.)
     */
    @Test
    fun `the app's own manifest declares no service`() {
        val manifest = xml("androidApp/src/main/AndroidManifest.xml")

        assertEquals(0, manifest.getElementsByTagName("service").length, "services declared by the app")
    }

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
    }
}
