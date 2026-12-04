package dev.ehsanfahad.darkchamber.app.export

import dev.ehsanfahad.darkchamber.feature.vault.api.ExportItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * Which of Android's pickers an export asks with, and what it hands them. One file opens the save
 * dialog on its own name and type — the user sees the name that will leave and may change it, and can
 * save into Download's root, which a folder picker cannot select. Several files ask for a folder.
 */
class ExportPickTest {
    @Test
    fun nothing_to_export_asks_nothing() {
        assertNull(exportPick(emptyList()))
    }

    @Test
    fun one_file_opens_the_save_dialog_on_its_stored_name_and_type() {
        assertEquals(
            ExportPick.SaveAs("IMG_20261204_101500.jpg", "image/jpeg"),
            exportPick(listOf(ExportItem("IMG_20261204_101500.jpg", "image/jpeg"))),
        )
    }

    @Test
    fun several_files_ask_for_a_folder() {
        assertEquals(
            ExportPick.Folder,
            exportPick(listOf(ExportItem("a.jpg", "image/jpeg"), ExportItem("b.pdf", "application/pdf"))),
        )
    }

    /** The save request is logged by nobody, but its string form must not carry the name anyway. */
    @Test
    fun a_save_request_never_prints_the_name() {
        assertFalse("secret-name" in ExportPick.SaveAs("secret-name.jpg", "image/jpeg").toString())
    }

    /**
     * A type the vault never learnt is sent as plain bytes: an empty type would make the save dialog
     * refuse, and a guessed one would let the provider add an extension the name never had.
     */
    @Test
    fun an_unknown_type_is_created_as_plain_bytes() {
        assertEquals("application/octet-stream", documentMime(""))
        assertEquals("application/octet-stream", documentMime("  "))
    }

    @Test
    fun a_known_type_is_created_as_it_is() {
        assertEquals("image/heic", documentMime("image/heic"))
    }
}
