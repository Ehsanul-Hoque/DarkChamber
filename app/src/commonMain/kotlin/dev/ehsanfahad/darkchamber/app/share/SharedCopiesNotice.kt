package dev.ehsanfahad.darkchamber.app.share

/**
 * The platform's notice of the shared copies, outside the app: what the countdown shows, where the user sees it while
 * in another app. Android binds one — a notification with Delete now — where notifications are allowed; iOS binds
 * none (its copies live only while its share sheet is up). It shows nothing of what was shared.
 */
interface SharedCopiesNotice {
    /** Show [state]: kept copies and their deadline, copies that could not be deleted, or nothing at all. */
    fun show(state: SharedCopiesState)
}
