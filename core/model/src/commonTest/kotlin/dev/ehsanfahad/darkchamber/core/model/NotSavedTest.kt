package dev.ehsanfahad.darkchamber.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class NotSavedTest {
    /**
     * The notice tells one line per reason in this order, so the order is what a user reads: the lock
     * first, a cause the code cannot name after the ones it can. Moving a reason reorders the notice;
     * the literal list is asserted so a reordering is a decision, not an accident.
     */
    @Test
    fun `reasons are in the order the notice tells them`() {
        assertEquals(
            listOf("Locked", "OutOfSpace", "TooShort", "CouldNotSave", "CouldNotVerify", "SavedUnfiled"),
            NotSavedReason.entries.map { it.name },
        )
    }

    /**
     * What can go unsaved: the camera's two kinds on their way in, an export's files on their way out to a folder,
     * and a share's copies on their way to another app.
     */
    @Test
    fun `kinds are the camera's two an export and a share`() {
        assertEquals(listOf("Photo", "Video", "Export", "Share"), NotSavedKind.entries.map { it.name })
    }
}
