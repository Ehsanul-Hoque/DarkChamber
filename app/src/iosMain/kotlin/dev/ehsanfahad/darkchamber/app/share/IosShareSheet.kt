package dev.ehsanfahad.darkchamber.app.share

import dev.ehsanfahad.darkchamber.app.export.ShareCopy
import dev.ehsanfahad.darkchamber.feature.vault.api.Handoff
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import kotlin.coroutines.resume

/**
 * iOS's share sheet as the [ShareSheet]: a share's copies offered as file URLs through `UIActivityViewController`,
 * which also lists the apps that open a file — so Open in… opens the same sheet for its one copy. The sheet's
 * completion handler answers: completed is a pick (the vault then locks), anything else is not; either way the share
 * ends as the sheet closes, and its copies are deleted then (no time to choose — [offersKeepChoice] is `false`).
 * A lock while the sheet is up dismisses it.
 *
 * Presented from [presenter], the app's root view controller. Which answer a close gives is decided in a tested
 * function ([sheetAnswer]); the sheet itself has not run on an iPhone. Nothing here logs.
 */
internal class IosShareSheet(
    private val presenter: () -> UIViewController?,
) : ShareSheet {
    override val offersKeepChoice: Boolean get() = false

    override suspend fun offer(
        copies: List<ShareCopy>,
        openIn: Boolean,
        onPicked: () -> Boolean,
    ): Handoff {
        // Open in… reaches here with its one copy only: the share checks that before any sheet is asked.
        val host = presenter()
        if (host == null || copies.isEmpty()) return Handoff.NotPicked
        val urls = copies.map { NSURL.fileURLWithPath(it.copy.path.toString()) }
        return suspendCancellableCoroutine { waiting ->
            val sheet = UIActivityViewController(activityItems = urls, applicationActivities = null)
            sheet.completionWithItemsHandler = { _, completed, _, _ ->
                val answer = sheetAnswer(completed)
                // The pick is handed over here, on the main thread, before anything else can run.
                if (answer == Handoff.Picked) onPicked()
                if (waiting.isActive) waiting.resume(answer)
            }
            // On an iPad the sheet is a popover and needs somewhere to point; on an iPhone this is ignored.
            sheet.popoverPresentationController?.sourceView = host.view
            waiting.invokeOnCancellation { sheet.dismissViewControllerAnimated(true, null) }
            host.presentViewController(sheet, animated = true, completion = null)
        }
    }
}

/** What the share sheet's close says: completed is an app picked and the share done; anything else, nothing picked. */
internal fun sheetAnswer(completed: Boolean): Handoff = if (completed) Handoff.Picked else Handoff.NotPicked
