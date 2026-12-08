package dev.ehsanfahad.darkchamber.app.picker

import androidx.activity.result.contract.ActivityResultContract
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Launch [contract] and suspend until it answers.
 *
 * Registered against `activityResultRegistry` directly rather than through
 * `registerForActivityResult`: the latter has to be called before the activity starts, and we launch
 * from a live screen. That makes unregistering our job; [awaitAnswer] decides when.
 *
 * Shared by every picker because this registration dance is where the bugs are, and two copies of it
 * would be two chances to get the teardown subtly different.
 */
internal suspend fun <I, O> FragmentActivity.awaitActivityResult(
    keyPrefix: String,
    contract: ActivityResultContract<I, O>,
    input: I,
    onAbandoned: (O) -> Unit = {},
): O =
    awaitAnswer(onAbandoned) { onAnswer ->
        val launcher = activityResultRegistry.register(nextPickerRequestKey(keyPrefix), contract) { onAnswer(it) }
        launcher.launch(input)
        Registration { launcher.unregister() }
    }

/** A registration for one answer, released by [unregister]. */
internal fun interface Registration {
    fun unregister()
}

/**
 * Registers through [register] — which also starts whatever will answer — and suspends until the answer arrives;
 * the registration is released when it does.
 *
 * An answer is never dropped. A cancelled wait (the vault locked while the picker was up) keeps listening, and its
 * answer goes to [onAbandoned]; so does one that arrives as the caller is cancelled, before it could take it. That is
 * how a picker which makes something on the user's pick — Android's save dialog creates the file — gets it removed.
 * If the answer never comes (the activity is destroyed first), the registration goes with the activity's registry.
 */
internal suspend fun <O> awaitAnswer(
    onAbandoned: (O) -> Unit,
    register: (onAnswer: (O) -> Unit) -> Registration,
): O =
    suspendCancellableCoroutine { continuation ->
        var registration: Registration? = null
        registration =
            register { result ->
                registration?.unregister()
                // A continuation already cancelled, or cancelled before the caller runs, hands the value to the
                // handler instead — both of the late cases in one call.
                continuation.resume(result) { _, late, _ -> onAbandoned(late) }
            }
    }

/**
 * A registry key that is unique among **live** registrations — `register` throws on one already in
 * use, and hashes of anything can repeat.
 *
 * One counter for every picker, so a document pick and a photo pick that overlap cannot collide
 * either. Requests only ever come from the main thread (a picker is presented from a screen), so a
 * plain counter is enough.
 */
internal fun nextPickerRequestKey(prefix: String): String = "$prefix-${requestCounter++}"

private var requestCounter = 0L
