package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerNotice
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The words of the confirmation before a web link leaves the vault, written from what can go wrong:
 * the address leaves the app, the browser keeps what it keeps, the site may learn of the visit, and
 * the vault locks once the browser has the address. Nothing here may promise what the app cannot keep.
 */
class LinkDialogCopyTest : ResourceTest() {
    private suspend fun dialog(): List<String> =
        listOf(
            ViewerFormat.linkTitle(),
            ViewerFormat.linkSite("example.com"),
            ViewerFormat.linkLeaves(),
            ViewerFormat.linkLocks(),
            ViewerFormat.linkOpen(),
            ViewerFormat.cancel(),
        ).map { it.resolve() }

    @Test
    fun the_dialog_asks_and_says_where_it_goes() =
        runTest {
            assertEquals("Open this link in your browser?", ViewerFormat.linkTitle().resolve())
            assertEquals("Site: evil.example", ViewerFormat.linkSite("evil.example").resolve())
        }

    /** The site is shown exactly as the file gives it, even where it looks like a format. */
    @Test
    fun the_site_is_shown_exactly_as_given() =
        runTest {
            assertEquals("Site: %1\$s.example", ViewerFormat.linkSite("%1\$s.example").resolve())
        }

    /** Each consequence the app cannot take back once the browser has the address. */
    @Test
    fun the_dialog_says_what_leaving_means() =
        runTest {
            assertEquals(
                "The address leaves the vault. Your browser may keep it in its history and sync it to your other devices, and the site can learn that it was opened.",
                ViewerFormat.linkLeaves().resolve(),
            )
            assertEquals("Opening it locks the vault.", ViewerFormat.linkLocks().resolve())
        }

    @Test
    fun the_buttons_say_what_they_do() =
        runTest {
            assertEquals("Open", ViewerFormat.linkOpen().resolve())
            assertEquals("Cancel", ViewerFormat.cancel().resolve())
        }

    /**
     * When nothing took the address, nothing left and nothing locked. The platform does not say why —
     * no app for web links, or this address refused — so it names no cause; it is the viewer's notice.
     */
    @Test
    fun the_notice_when_no_app_took_it() =
        runTest {
            assertEquals("No app opened this link.", ViewerFormat.linkNotOpened().resolve())
            assertEquals(ViewerFormat.linkNotOpened(), ViewerFormat.notice(ViewerNotice.LinkNotOpened))
        }

    /**
     * No word the app cannot stand behind: what the browser and the site do is theirs, so nothing is
     * called safe or private; the visit may be seen, so nothing says it will not be; and "will"
     * about the site would be false offline — it says "can".
     */
    @Test
    fun the_dialog_promises_nothing_the_app_cannot_keep() =
        runTest {
            val words = (dialog() + ViewerFormat.linkNotOpened().resolve()).joinToString(" ").lowercase()
            for (claim in listOf(
                "safe",
                "secure",
                "private",
                "encrypt",
                "protect",
                "anonym",
                "trust",
                "verified",
                "won't",
                "will not",
                "never",
                "will know",
            )) {
                assertFalse(claim in words, "the dialog must not say \"$claim\"")
            }
        }
}
