package dev.ehsanfahad.darkchamber.app.share

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The decisions behind Android's notification of the shared copies: when the permission is asked, and which arrival at
 * the receiver deletes everything now. Posting the notification needs a device and is checked on one.
 */
class SharedCopiesNotificationTest {
    @Test
    fun the_permission_is_asked_from_android_13_while_not_granted() {
        assertTrue(asksForNotifications(sdk = 33, granted = false))
        assertTrue(asksForNotifications(sdk = 37, granted = false))
    }

    /** Before 13 notifications need no permission; once granted there is nothing to ask. */
    @Test
    fun nothing_is_asked_before_13_or_once_granted() {
        assertFalse(asksForNotifications(sdk = 32, granted = false))
        assertFalse(asksForNotifications(sdk = 24, granted = false))
        assertFalse(asksForNotifications(sdk = 33, granted = true))
    }

    @Test
    fun the_notifications_delete_now_deletes_now() {
        assertTrue(deletesNow(DELETE_NOW_ACTION))
    }

    /** The wake carries no action: it reads the copies again, deleting only what is past its deadline. */
    @Test
    fun the_wake_and_anything_else_do_not() {
        assertFalse(deletesNow(null))
        assertFalse(deletesNow(""))
        assertFalse(deletesNow("android.intent.action.BOOT_COMPLETED"))
    }
}
