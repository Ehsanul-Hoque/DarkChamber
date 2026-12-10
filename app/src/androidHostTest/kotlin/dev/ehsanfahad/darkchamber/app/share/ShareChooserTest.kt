package dev.ehsanfahad.darkchamber.app.share

import android.app.PendingIntent
import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The decisions behind Android's chooser: which action offers the copies, which type each carries, and when the
 * chooser has answered. Building and starting the intents needs a device and is checked on one.
 */
class ShareChooserTest {
    // The action.

    @Test
    fun one_copy_is_sent_and_several_are_sent_together() {
        assertEquals(ShareAction.Send, shareAction(copies = 1, openIn = false))
        assertEquals(ShareAction.SendMany, shareAction(copies = 2, openIn = false))
        assertEquals(ShareAction.SendMany, shareAction(copies = 40, openIn = false))
    }

    @Test
    fun open_in_views_its_one_copy() {
        assertEquals(ShareAction.View, shareAction(copies = 1, openIn = true))
    }

    @Test
    fun nothing_is_offered_for_no_copies_or_open_in_of_several() {
        assertNull(shareAction(copies = 0, openIn = false))
        assertNull(shareAction(copies = 0, openIn = true))
        assertNull(shareAction(copies = 2, openIn = true))
    }

    // The types.

    @Test
    fun a_stored_type_is_carried_in_lower_case_without_parameters() {
        assertEquals("image/jpeg", intentMime("image/jpeg"))
        assertEquals("application/pdf", intentMime("Application/PDF"))
        assertEquals("text/plain", intentMime(" text/plain; charset=utf-8"))
    }

    /** A type no app could match on is offered as bytes, which every app taking any file accepts. */
    @Test
    fun an_unreadable_type_is_offered_as_bytes() {
        listOf("", "image", "/jpeg", "image/", "image/jpeg/x", "image /jpeg").forEach {
            assertEquals("application/octet-stream", intentMime(it), it)
        }
    }

    @Test
    fun copies_of_one_type_share_it() {
        assertEquals("image/jpeg", sharedMime(listOf("image/jpeg", "IMAGE/JPEG")))
    }

    @Test
    fun copies_of_one_kind_share_the_kind() {
        assertEquals("image/*", sharedMime(listOf("image/jpeg", "image/png")))
        assertEquals("video/*", sharedMime(listOf("video/mp4", "video/quicktime", "video/mp4")))
    }

    @Test
    fun copies_of_several_kinds_take_any_type() {
        assertEquals("*/*", sharedMime(listOf("image/jpeg", "video/mp4")))
        assertEquals("*/*", sharedMime(listOf("image/jpeg", "")))
        assertEquals("*/*", sharedMime(emptyList()))
    }

    // The answer.

    private fun ChooserWatch.after(vararg events: ChooserEvent): List<Handoff?> = events.map { seen(it) }

    /** A new observer is told the activity's state first — a resume that is no answer. */
    @Test
    fun a_resume_before_the_chooser_came_up_is_no_answer() {
        assertEquals(listOf(null, null), ChooserWatch().after(ChooserEvent.Resumed, ChooserEvent.Paused))
    }

    @Test
    fun back_from_the_chooser_with_no_pick_is_not_picked() {
        assertEquals(
            listOf(null, null, Handoff.NotPicked),
            ChooserWatch().after(ChooserEvent.Resumed, ChooserEvent.Paused, ChooserEvent.Resumed),
        )
    }

    @Test
    fun a_reported_pick_is_picked() {
        assertEquals(listOf(null, Handoff.Picked), ChooserWatch().after(ChooserEvent.Paused, ChooserEvent.Chosen))
    }

    /** The activity going away while the chooser is up leaves nobody to hand the copies over for. */
    @Test
    fun the_activity_gone_is_not_picked() {
        assertEquals(listOf(null, Handoff.NotPicked), ChooserWatch().after(ChooserEvent.Paused, ChooserEvent.Gone))
    }

    /** Answered once: a pick reported after the dismissal, or a resume after the pick, changes nothing. */
    @Test
    fun only_the_first_answer_counts() {
        assertEquals(
            listOf(null, Handoff.NotPicked, null),
            ChooserWatch().after(ChooserEvent.Paused, ChooserEvent.Resumed, ChooserEvent.Chosen),
        )
        assertEquals(
            listOf(null, Handoff.Picked, null, null),
            ChooserWatch().after(ChooserEvent.Paused, ChooserEvent.Chosen, ChooserEvent.Resumed, ChooserEvent.Gone),
        )
    }

    // The pick callback.

    @Test
    fun the_pick_callback_is_mutable_from_android_12() {
        assertEquals(PendingIntent.FLAG_UPDATE_CURRENT, chooserCallbackFlags(30))
        assertEquals(PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE, chooserCallbackFlags(31))
        assertEquals(PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE, chooserCallbackFlags(37))
    }
}
