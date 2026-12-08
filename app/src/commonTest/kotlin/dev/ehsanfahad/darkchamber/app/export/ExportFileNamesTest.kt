package dev.ehsanfahad.darkchamber.app.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * What a file exported into a folder is called there. Where the platform settles a name already taken
 * (Android's providers), it does; where the app writes into the folder itself (iOS), these choose:
 * the stored name first, then " (1)", " (2)"… before the extension, as the platforms' own copies do.
 */
class ExportFileNamesTest {
    @Test
    fun the_first_try_is_the_stored_name() {
        assertEquals("IMG_20261204_101500.jpg", exportFileName("IMG_20261204_101500.jpg", 0))
    }

    @Test
    fun later_tries_number_the_name_before_its_extension() {
        assertEquals("IMG_1.jpg", exportFileName("IMG_1.jpg", 0))
        assertEquals("IMG_1 (1).jpg", exportFileName("IMG_1.jpg", 1))
        assertEquals("IMG_1 (2).jpg", exportFileName("IMG_1.jpg", 2))
        assertEquals("notes (12).md", exportFileName("notes.md", 12))
    }

    /** Only the last extension moves: a name is not parsed for what its dots might mean. */
    @Test
    fun only_the_last_extension_stays_after_the_number() {
        assertEquals("backup.tar (1).gz", exportFileName("backup.tar.gz", 1))
    }

    @Test
    fun a_name_without_an_extension_takes_the_number_at_its_end() {
        assertEquals("README (1)", exportFileName("README", 1))
    }

    /** A leading dot names a hidden file, not an extension; a trailing dot ends no extension. */
    @Test
    fun a_dot_at_either_end_is_not_an_extension() {
        assertEquals(".profile (1)", exportFileName(".profile", 1))
        assertEquals("draft. (1)", exportFileName("draft.", 1))
    }

    /**
     * The name is the stored one, unchanged — except where it could not be a file's name in that
     * folder at all: a slash would reach into another folder, so it becomes an underscore, as does a
     * NUL; an empty name, "." and ".." name no file and become "_".
     */
    @Test
    fun a_name_that_could_leave_the_folder_is_kept_inside_it() {
        assertEquals("_.._etc_passwd", exportFileName("/../etc/passwd", 0))
        assertEquals("a_b.txt", exportFileName("a/b.txt", 0))
        assertEquals("a_b.txt", exportFileName("a" + Char(0) + "b.txt", 0))
        assertEquals("_", exportFileName("", 0))
        assertEquals("_", exportFileName(".", 0))
        assertEquals("_", exportFileName("..", 0))
        assertEquals("_ (1)", exportFileName("..", 1))
    }

    @Test
    fun every_other_character_is_kept() {
        val accented = "Caf" + Char(0xE9) + ": notes — 2026 (draft)\\ v2.md"
        assertEquals(accented, exportFileName(accented, 0))
    }

    @Test
    fun the_first_free_name_is_the_one_created() {
        val taken = setOf("IMG_1.jpg", "IMG_1 (1).jpg")
        val tried = mutableListOf<String>()

        val created =
            firstFreeName("IMG_1.jpg") { candidate ->
                tried += candidate
                candidate !in taken
            }

        assertEquals("IMG_1 (2).jpg", created)
        assertEquals(listOf("IMG_1.jpg", "IMG_1 (1).jpg", "IMG_1 (2).jpg"), tried)
    }

    /** A folder holding every numbered name up to the limit is not searched for ever. */
    @Test
    fun a_folder_with_every_try_taken_gives_up() {
        var tries = 0

        assertNull(
            firstFreeName("IMG_1.jpg") {
                tries++
                false
            },
        )
        assertEquals(MAX_NAME_TRIES, tries)
    }

    /** A failure that is not "taken" is the caller's to report, not a reason to try the next name. */
    @Test
    fun a_failure_other_than_taken_stops_the_search() {
        var tries = 0

        assertFailsWith<IllegalStateException> {
            firstFreeName("a.jpg") {
                tries++
                error("disk gone")
            }
        }
        assertEquals(1, tries)
    }
}
