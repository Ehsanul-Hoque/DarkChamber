package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.model.VaultItemKind
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import dev.ehsanfahad.darkchamber.feature.vault.api.AlbumTileName
import dev.ehsanfahad.darkchamber.feature.vault.api.FormatNote
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItem
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItemMeta
import dev.ehsanfahad.darkchamber.feature.vault.api.PdfPageSize
import dev.ehsanfahad.darkchamber.feature.vault.api.PlayerKind
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenOrientation
import dev.ehsanfahad.darkchamber.feature.vault.api.TextKind
import dev.ehsanfahad.darkchamber.feature.vault.api.TrackNote
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerNotice
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerPage
import dev.ehsanfahad.darkchamber.feature.vault.api.label
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A page with no viewer here, carrying the grid's badge for its kind. */
internal val notViewable = ViewerPage.NotViewable(GalleryFormat.typeBadge(GalleryItemMeta.Readable("a.zip", "")))

/** Every page that says something in place of a picture. */
internal val everyMessagePage: List<ViewerPage> =
    listOf(
        notViewable,
        ViewerPage.TooLarge,
        ViewerPage.CantShow,
        ViewerPage.CantPlay,
        ViewerPage.PasswordProtected,
        ViewerPage.Unreadable,
        ViewerPage.NotText,
        ViewerPage.Unverified,
        ViewerPage.StoppedUnverified,
        ViewerPage.NeedsUpdate,
        ViewerPage.CouldntOpen,
    )

/** [text] says none of [words], in any case. */
internal fun assertSaysNone(
    text: String,
    vararg words: String,
) {
    for (word in words) assertFalse(text.contains(word, ignoreCase = true), "\"$text\" must not say \"$word\"")
}

/**
 * What the viewer says, tested from what each line must **not** claim — the only way a rewrite of
 * the wording cannot quietly bring an overclaim back. The player's lines are in
 * [ViewerPlayerFormatTest], a PDF's in [ViewerPdfFormatTest].
 *
 * Every expectation is the English a user reads, resolved from the module's resources: a change to
 * the strings that changes what is read fails here.
 */
class ViewerFormatTest : ResourceTest() {
    private suspend fun message(page: ViewerPage): String =
        assertNotNull(ViewerFormat.pageMessage(page), "a message for $page").resolve().also {
            assertTrue(it.isNotBlank(), "the message for $page says something")
        }

    @Test
    fun every_page_but_the_picture_and_the_wait_says_something() =
        runTest {
            everyMessagePage.forEach { message(it) }
            assertNull(ViewerFormat.pageMessage(ViewerPage.Picture))
            assertNull(ViewerFormat.pageMessage(ViewerPage.Loading))
            assertNull(ViewerFormat.pageMessage(ViewerPage.Text(TextKind.Plain)), "the text itself is the page")
        }

    /** Each page's line, as written — the tests below read their claims; this pins every word. */
    @Test
    fun every_page_message_reads_as_it_did() =
        runTest {
            assertEquals("This file can't be opened here.", message(notViewable))
            assertEquals("This file is too large to open here.", message(ViewerPage.TooLarge))
            assertEquals("This file can't be shown on this device.", message(ViewerPage.CantShow))
            assertEquals("This device can't play this file.", message(ViewerPage.CantPlay))
            assertEquals(
                "This PDF is locked with a password, which can't be entered here.",
                message(ViewerPage.PasswordProtected),
            )
            assertEquals(
                "This PDF can't be read here. It is unchanged since it was saved.",
                message(ViewerPage.Unreadable),
            )
            assertEquals(
                "This file couldn't be verified, so none of it is shown. It may have changed since it was saved.",
                message(ViewerPage.Unverified),
            )
            assertEquals(
                "This file couldn't be verified from here on, so playback stopped. It may have changed since it was saved.",
                message(ViewerPage.StoppedUnverified),
            )
            assertEquals(
                "This file was saved by a newer version of DarkChamber. Update the app to open it.",
                message(ViewerPage.NeedsUpdate),
            )
            assertEquals("This file couldn't be opened.", message(ViewerPage.CouldntOpen))
        }

    /**
     * Bytes that are not text this viewer reads: the vault checked every one, so it is the file that was
     * added — unchanged — and why it is not text (another encoding? not text at all?) is not known.
     */
    @Test
    fun a_file_that_is_not_text_says_it_is_unchanged_and_names_no_cause() =
        runTest {
            val text = message(ViewerPage.NotText)
            assertEquals("This file can't be shown as text here. It is unchanged since it was saved.", text)
            assertSaysNone(text, "binary", "encoding", "utf", "because", "damage", "corrupt", "safe", "intact")
        }

    /**
     * Nothing was read for this page, so nothing is known about the bytes: it may not call the file
     * "safe" or "intact". Nor may it promise when a viewer arrives.
     */
    @Test
    fun a_kind_with_no_viewer_yet_promises_nothing_about_the_file_or_the_future() =
        runTest {
            val text = message(notViewable)
            assertTrue(text.contains("can't be opened here", ignoreCase = true), text)
            assertSaysNone(text, "safe", "intact", "protected", "soon", "later", "update", "yet to")
        }

    /**
     * A decoder that declines an intact file is not damage, and a file too big to hold is not
     * either: neither page may sound like something is wrong with the file.
     */
    @Test
    fun the_pages_for_a_working_file_never_sound_like_damage() =
        runTest {
            for (
            page in listOf(
                notViewable,
                ViewerPage.TooLarge,
                ViewerPage.CantShow,
                ViewerPage.CantPlay,
                ViewerPage.PasswordProtected,
                ViewerPage.Unreadable,
                ViewerPage.NotText,
                ViewerPage.NeedsUpdate,
            )
            ) {
                assertSaysNone(message(page), "damage", "corrupt", "tamper", "verif", "integrity", "broken")
            }
        }

    /**
     * A PDF locked with a password: the lock is the reason, and it is one this app cannot open — there
     * is nowhere to type it. Nothing about the file's state, and no promise that it can be opened later.
     */
    @Test
    fun a_password_protected_pdf_says_the_password_cannot_be_entered_here() =
        runTest {
            val text = message(ViewerPage.PasswordProtected)
            assertTrue(text.contains("password", ignoreCase = true), text)
            assertTrue(text.contains("can't be entered here", ignoreCase = true), text)
            assertSaysNone(text, "wrong", "incorrect", "safe", "secure", "encrypted", "soon", "later", "update")
        }

    /**
     * A PDF the renderer will not read was still verified by the vault: it is exactly the file that was
     * added. So the line may say it is unchanged — that much is known — and puts the limit on reading
     * it here, naming no cause (malformed? a feature the renderer refuses?) it was never told.
     */
    @Test
    fun an_unreadable_pdf_says_it_is_unchanged_and_names_no_cause() =
        runTest {
            val text = message(ViewerPage.Unreadable)
            assertTrue(text.contains("can't be read here", ignoreCase = true), text)
            assertTrue(text.contains("unchanged", ignoreCase = true), text)
            assertSaysNone(
                text,
                "because",
                "format",
                "malformed",
                "invalid",
                "unsupported",
                "safe",
                "intact",
                "this device",
            )
        }

    /**
     * A failed integrity check says what is known — it could not be verified, and so none of it is
     * shown — and that the file may have changed. It never names a cause it cannot know.
     */
    @Test
    fun an_unverified_file_says_what_is_known_and_names_no_cause() =
        runTest {
            val text = message(ViewerPage.Unverified)
            assertTrue(text.contains("couldn't be verified", ignoreCase = true), text)
            assertTrue(text.contains("none of it is shown", ignoreCase = true), text)
            assertSaysNone(text, "tamper", "corrupt", "attack", "hack", "safe", "damaged")
        }

    /**
     * A clip that failed its check partway through playing: some of it was shown — every part that
     * played was verified — so it must not say none of it was; it says playback stopped and why it
     * knows, and, like the page above, names no cause and never calls what played safe.
     */
    @Test
    fun a_clip_stopped_partway_says_playback_stopped_not_that_none_was_shown() =
        runTest {
            val text = message(ViewerPage.StoppedUnverified)
            assertTrue(text.contains("couldn't be verified", ignoreCase = true), text)
            assertTrue(text.contains("playback stopped", ignoreCase = true), text)
            assertTrue(text.contains("may have changed", ignoreCase = true), text)
            assertSaysNone(text, "none of it", "tamper", "corrupt", "attack", "hack", "safe", "damaged")
        }

    /**
     * No decoder here plays it: the limit is the device, and the line says so. It does not blame the
     * file or the vault, and it does not name a cause (a format, a codec) it was never told.
     */
    @Test
    fun a_file_this_device_cannot_play_puts_the_limit_on_the_device() =
        runTest {
            val text = message(ViewerPage.CantPlay)
            assertTrue(text.contains("this device can't play", ignoreCase = true), text)
            assertSaysNone(text, "vault", "DarkChamber", "format", "codec", "unsupported", "because", "safe", "intact")
        }

    /**
     * A note on a page that plays in part says what is missing, and that the device is the limit — never
     * that the file is damaged, and never a cause it does not know.
     */
    @Test
    fun a_note_says_which_part_is_missing_and_puts_the_limit_on_the_device() =
        runTest {
            val noPicture = ViewerFormat.trackNote(TrackNote.NoPicture).resolve()
            val noSound = ViewerFormat.trackNote(TrackNote.NoSound).resolve()
            assertEquals("Video can't be shown on this device", noPicture)
            assertEquals("No sound — this device can't play this audio", noSound)
            for (text in listOf(noPicture, noSound)) {
                assertSaysNone(
                    text,
                    "damage",
                    "corrupt",
                    "tamper",
                    "verif",
                    "integrity",
                    "broken",
                    "vault",
                    "format",
                    "codec",
                )
            }
        }

    @Test
    fun a_file_from_a_newer_app_says_to_update_it() =
        runTest {
            assertTrue(message(ViewerPage.NeedsUpdate).contains("update", ignoreCase = true))
        }

    /** "Couldn't be opened" — and why is not known, so no why. */
    @Test
    fun a_file_that_would_not_open_names_no_cause() =
        runTest {
            assertSaysNone(
                message(ViewerPage.CouldntOpen),
                "because",
                "damage",
                "corrupt",
                "tamper",
                "missing",
                "deleted",
                "space",
            )
        }

    // --- the bar ----------------------------------------------------------------------------------

    @Test
    fun the_bar_names_the_item_or_says_its_name_cant_be_verified() =
        runTest {
            assertEquals("beach.jpg", ViewerFormat.title(GalleryItemMeta.Readable("beach.jpg", "image/jpeg")).resolve())
            assertEquals(
                GalleryItemMeta.Unreadable.label(),
                ViewerFormat.title(GalleryItemMeta.Unreadable),
                "the grid's own wording",
            )
            assertEquals("Can't be verified", ViewerFormat.title(GalleryItemMeta.Unreadable).resolve())
        }

    /** One-based, the way a person counts; the pager is zero-based. */
    @Test
    fun the_position_counts_from_one() =
        runTest {
            assertEquals("1 of 1", ViewerFormat.position(index = 0, count = 1).resolve())
            assertEquals("12 of 340", ViewerFormat.position(index = 11, count = 340).resolve())
        }

    // --- details ----------------------------------------------------------------------------------

    private val now = 1_800_000_000_000L

    private fun item(
        meta: GalleryItemMeta,
        size: Long = 3_565_158,
        createdAt: Long = now - 3 * 86_400_000L,
    ) = GalleryItem(id = byteArrayOf(1), kind = VaultItemKind.FILE, size = size, createdAt = createdAt, meta = meta)

    private suspend fun rows(
        item: GalleryItem,
        album: AlbumTileName?,
    ): Map<String, String> =
        ViewerFormat.details(item, album, now).associate { it.label.resolve() to it.value.resolve() }

    @Test
    fun details_list_name_type_size_age_and_album() =
        runTest {
            val rows = rows(item(GalleryItemMeta.Readable("beach.jpg", "image/jpeg")), AlbumTileName.Readable("Trip"))

            assertEquals(listOf("Name", "Type", "Size", "Added", "Album"), rows.keys.toList(), "in this order")
            assertEquals("beach.jpg", rows["Name"])
            assertEquals("Image · JPEG", rows["Type"])
            assertEquals("3.3 MiB", rows["Size"], "the gallery's own size format")
            assertEquals(GalleryFormat.size(3_565_158).resolve(), rows["Size"])
            assertEquals("3d ago", rows["Added"], "the gallery's coarse age, on purpose")
            assertEquals(GalleryFormat.age(now - 3 * 86_400_000L, now).resolve(), rows["Added"])
            assertEquals("Trip", rows["Album"])
        }

    @Test
    fun the_type_reads_as_a_family_and_a_format() =
        runTest {
            suspend fun type(mime: String) = rows(item(GalleryItemMeta.Readable("x", mime)), null)["Type"]
            assertEquals("Video · MP4", type("video/mp4"))
            assertEquals("Audio · MPEG", type("audio/mpeg"))
            assertEquals("PDF", type("application/pdf"))
            assertEquals("Text · PLAIN", type("text/plain"))
            assertEquals("File · ZIP", type("application/zip"))
            assertEquals("Image · SVG+XML", type("image/svg+xml; charset=utf-8"), "parameters dropped")
            assertEquals("File", type("application/octet-stream"), "an unspecific type says no more than it knows")
            assertEquals("Image", type("image"), "a family with no format names the family")
        }

    @Test
    fun an_unfiled_item_says_so() =
        runTest {
            assertEquals(
                "Not in an album",
                rows(item(GalleryItemMeta.Readable("x", "image/png")), album = null)["Album"],
            )
        }

    /** Unverifiable details are said once per field, in the grid's own words — never guessed. */
    @Test
    fun details_that_will_not_open_say_so_and_guess_nothing() =
        runTest {
            val unverifiable = GalleryItemMeta.Unreadable.label().resolve()
            val rows = rows(item(GalleryItemMeta.Unreadable), AlbumTileName.Unreadable)

            assertEquals(unverifiable, rows["Name"])
            assertEquals(unverifiable, rows["Type"])
            assertEquals(unverifiable, rows["Album"], "an album whose name will not open reads the same way")
            assertEquals(GalleryFormat.size(3_565_158).resolve(), rows["Size"], "the plaintext columns are still known")
        }

    /**
     * The size is what the user handed over, not what the vault occupies (the container adds a header
     * and a tag per chunk), so it is labelled "Size" and never anything about space or storage.
     */
    @Test
    fun the_size_is_never_called_space_used() =
        runTest {
            val rows = ViewerFormat.details(item(GalleryItemMeta.Readable("x", "image/png")), null, now)
            for (row in rows) assertSaysNone(row.label.resolve(), "space", "storage", "disk", "used")
        }

    // --- delete ------------------------------------------------------------------------------------

    @Test
    fun the_delete_question_counts_what_it_will_delete() =
        runTest {
            assertEquals("Delete this file?", ViewerFormat.deleteQuestion(1).resolve())
            assertEquals("Delete 3 files?", ViewerFormat.deleteQuestion(3).resolve())
            assertEquals("Delete", ViewerFormat.deleteAction(1).resolve())
            assertEquals("Delete 3", ViewerFormat.deleteAction(3).resolve(), "the button says the scale too")
        }

    /**
     * Permanent, and why: the key is destroyed, so the app can never open it again. That is what the
     * code guarantees. It must not claim more — the flash may keep old blocks, and the threat model
     * says so — so nothing about erasing, wiping, or what anyone else could do. Both forms, because an
     * absence test that reads one branch proves nothing about the other.
     */
    @Test
    fun the_delete_explanation_says_permanent_and_claims_no_more() =
        runTest {
            for (count in listOf(1, 4)) {
                val text = ViewerFormat.deleteExplanation(count).resolve()
                assertTrue(text.contains("key", ignoreCase = true), text)
                assertTrue(text.contains("never open", ignoreCase = true), text)
                assertSaysNone(
                    text,
                    "erase",
                    "wipe",
                    "anyone",
                    "no one",
                    "nobody",
                    "unrecoverable",
                    "forensic",
                    "secure",
                    "trace",
                    "undo",
                    "trash",
                    "bin",
                )
            }
        }

    /** Each form of the explanation, as written: one file, then many. */
    @Test
    fun the_delete_explanation_reads_as_it_did() =
        runTest {
            assertEquals(
                "It will be removed from the vault for good. Its key is destroyed, so DarkChamber can never open it again.",
                ViewerFormat.deleteExplanation(1).resolve(),
            )
            assertEquals(
                "They will be removed from the vault for good. Their keys are destroyed, so DarkChamber can never open them again.",
                ViewerFormat.deleteExplanation(4).resolve(),
            )
        }

    @Test
    fun the_result_counts_what_was_deleted() =
        runTest {
            assertEquals("1 file deleted.", ViewerFormat.deleted(1).resolve())
            assertEquals("5 files deleted.", ViewerFormat.deleted(5).resolve())
            assertEquals("Nothing was deleted.", ViewerFormat.deleted(0).resolve())
        }

    /**
     * A page with no picture still says what kind of file it is, as the grid's tile does — and a page
     * that failed its check, or whose details will not open, carries the grid's warning mark instead.
     */
    @Test
    fun a_page_without_a_picture_carries_the_grids_badge() =
        runTest {
            val jpeg = GalleryItemMeta.Readable("a.jpg", "image/jpeg")
            val mp4 = GalleryItemMeta.Readable("a.mp4", "video/mp4")
            assertEquals(
                "VID",
                ViewerFormat.pageBadge(ViewerPage.NotViewable(GalleryFormat.typeBadge(mp4)), mp4).resolve(),
            )
            assertEquals(GalleryFormat.typeBadge(jpeg), ViewerFormat.pageBadge(ViewerPage.TooLarge, jpeg))
            assertEquals(GalleryFormat.typeBadge(jpeg), ViewerFormat.pageBadge(ViewerPage.CantShow, jpeg))
            val markdown = GalleryItemMeta.Readable("notes.md", "application/octet-stream")
            assertEquals(
                "TXT",
                ViewerFormat.pageBadge(ViewerPage.TooLarge, markdown).resolve(),
                "the badge follows the text rule",
            )
            assertEquals("!", ViewerFormat.pageBadge(ViewerPage.Unverified, jpeg).resolve())
            assertEquals("!", ViewerFormat.pageBadge(ViewerPage.StoppedUnverified, mp4).resolve())
            assertEquals("!", ViewerFormat.pageBadge(ViewerPage.CouldntOpen, GalleryItemMeta.Unreadable).resolve())
        }

    /** A page that names no kind of its own shows the badge it was given — not one worked out again. */
    @Test
    fun a_page_with_no_viewer_shows_the_badge_it_carries() {
        val carried = GalleryFormat.typeBadge(GalleryItemMeta.Readable("x.zip", "application/zip"))
        val jpeg = GalleryItemMeta.Readable("a.jpg", "image/jpeg")
        assertEquals(carried, ViewerFormat.pageBadge(ViewerPage.NotViewable(carried), jpeg))
    }

    @Test
    fun the_dialogs_buttons_say_what_they_do() =
        runTest {
            assertEquals("Cancel", ViewerFormat.cancel().resolve())
            assertEquals("Deleting…", ViewerFormat.deleting().resolve())
        }

    /** The viewer deletes one file at a time, and says which way it went. */
    @Test
    fun the_viewers_notice_is_the_one_file_result_or_the_refusal() =
        runTest {
            assertEquals("1 file deleted.", ViewerFormat.notice(ViewerNotice.Deleted).resolve())
            assertEquals(
                "Couldn't delete. Nothing was deleted.",
                ViewerFormat.notice(ViewerNotice.DeleteFailed).resolve(),
            )
        }

    /** A refused delete is all or nothing in the catalog, so "nothing was deleted" is true; why is unknown. */
    @Test
    fun a_failed_delete_says_nothing_was_deleted_and_names_no_cause() =
        runTest {
            val text = ViewerFormat.deleteFailed().resolve()
            assertTrue(text.contains("nothing was deleted", ignoreCase = true), text)
            assertSaysNone(text, "because", "space", "locked", "damage", "permission")
        }

    @Test
    fun the_bar_actions_are_named_for_what_they_do() =
        runTest {
            assertEquals("Back", ViewerFormat.back().resolve())
            assertEquals("Details", ViewerFormat.detailsAction().resolve())
            assertEquals("Delete", ViewerFormat.deleteAction(1).resolve())
        }

    /** Only an integrity failure takes the warning style — at open or mid-play; styling is a claim too. */
    @Test
    fun only_the_unverified_pages_are_warnings() {
        assertTrue(ViewerFormat.pageIsWarning(ViewerPage.Unverified))
        assertTrue(ViewerFormat.pageIsWarning(ViewerPage.StoppedUnverified))
        val integrity = setOf<ViewerPage>(ViewerPage.Unverified, ViewerPage.StoppedUnverified)
        for (page in everyMessagePage - integrity + ViewerPage.Picture + ViewerPage.Loading) {
            assertEquals(false, ViewerFormat.pageIsWarning(page), "for $page")
        }
    }

    // ---- a text file ----------------------------------------------------------------------------------

    @Test
    fun the_thumbs_bubble_counts_lines_from_one() =
        runTest {
            assertEquals("Line 1", ViewerFormat.fastScrollLine(0).resolve())
            assertEquals(
                "Line 1000",
                ViewerFormat.fastScrollLine(999).resolve(),
                "ungrouped, as the viewer's other counts",
            )
        }

    @Test
    fun the_switch_names_the_view_shown_and_says_what_a_tap_does() =
        runTest {
            assertEquals("Formatted", ViewerFormat.textViewName(formatted = true).resolve())
            assertEquals("Plain", ViewerFormat.textViewName(formatted = false).resolve())
            assertEquals("Show as written", ViewerFormat.textViewAction(formatted = true).resolve())
            assertEquals("Show formatted", ViewerFormat.textViewAction(formatted = false).resolve())
        }

    /** Read and verified: the limit is this viewer's, never the file's state. */
    @Test
    fun a_note_says_why_there_is_no_formatted_view_and_nothing_about_the_file() =
        runTest {
            assertEquals(
                "Shown as written: too large to format here.",
                ViewerFormat.formatNote(FormatNote.TooLarge).resolve(),
            )
            assertEquals(
                "Shown as written: too complex to format here.",
                ViewerFormat.formatNote(FormatNote.TooComplex).resolve(),
            )
            assertEquals(
                "Shown as written: not valid JSON, so it can't be formatted.",
                ViewerFormat.formatNote(FormatNote.NotJson).resolve(),
            )
            val words =
                FormatNote.entries
                    .map { ViewerFormat.formatNote(it).resolve() }
                    .joinToString(" ")
                    .lowercase()
            for (claim in listOf("damaged", "corrupt", "broken", "changed", "error")) assertFalse(claim in words, claim)
        }

    @Test
    fun a_task_box_is_said_as_done_or_not() =
        runTest {
            assertEquals("Done", ViewerFormat.taskSpoken(done = true).resolve())
            assertEquals("Not done", ViewerFormat.taskSpoken(done = false).resolve())
        }

    @Test
    fun an_image_says_it_is_one_and_keeps_its_place_without_a_description() =
        runTest {
            assertEquals("[Image: a cat]", ViewerFormat.imageText("a cat").resolve())
            assertEquals("[Image]", ViewerFormat.imageText("").resolve())
            assertEquals("[Image]", ViewerFormat.imageText("  ").resolve())
            assertEquals(
                "[Image: %1\$s]",
                ViewerFormat.imageText("%1\$s").resolve(),
                "a description is the file's own words",
            )
        }
}
