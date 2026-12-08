package dev.ehsanfahad.darkchamber.app.picker

import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import kotlin.coroutines.resume

/**
 * Present [controller] from this view controller and suspend until the user picks (the URLs) or
 * cancels (an empty list). Shared by the import and export pickers, because the delegate's lifetime is
 * where the bug lives and two copies would be two chances to get it wrong.
 *
 * `UIDocumentPickerViewController.delegate` is a **weak** property, so the controller does not keep our
 * bridge object alive. Without [held] the delegate can be collected between presenting the picker and
 * the user tapping, after which neither callback fires and the caller suspends for ever. A set rather
 * than one field so overlapping picks cannot evict each other's delegate. Only ever touched on the main
 * thread — presentation and UIKit callbacks both run there.
 */
internal suspend fun UIViewController.awaitDocumentPick(
    controller: UIDocumentPickerViewController,
    held: MutableSet<NSObject>,
): List<NSURL> =
    suspendCancellableCoroutine { continuation ->
        var delegate: PickerDelegate? = null
        delegate =
            PickerDelegate { picked ->
                // Released once the picker has spoken; UIKit zeroes its weak reference, so a stray later
                // message finds nil rather than a dangling object.
                delegate?.let(held::remove)
                continuation.resume(picked)
            }
        held += delegate
        controller.delegate = delegate
        continuation.invokeOnCancellation {
            held.remove(delegate)
            controller.dismissViewControllerAnimated(true, null)
        }
        presentViewController(controller, animated = true, completion = null)
    }

/**
 * Bridges the picker's delegate callbacks into the coroutine. Both outcomes — a pick and a
 * cancellation — resume exactly once; an empty list means cancelled, an ordinary outcome rather than a
 * failure.
 */
private class PickerDelegate(
    private val onResult: (List<NSURL>) -> Unit,
) : NSObject(),
    UIDocumentPickerDelegateProtocol {
    private var resumed = false

    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        deliver(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        deliver(emptyList())
    }

    private fun deliver(urls: List<NSURL>) {
        if (resumed) return
        resumed = true
        onResult(urls)
    }
}
