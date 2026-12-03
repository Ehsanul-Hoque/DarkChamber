package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import kotlinx.io.RawSink

/**
 * Removes the details a photo, image or video carries about where, when and with what it was made, without
 * touching its picture or sound.
 *
 * Two steps, so a caller can show what will be removed before anything is written: [plan] reads only the
 * file's metadata structure and says what cleaning it means, and [apply] streams the whole file through
 * that plan into a sink, in bounded memory.
 */
object Scrubber {
    /**
     * Reads [source]'s structure and answers whether it can be cleaned, and how. A failed read is returned
     * as the source reported it.
     *
     * Not built yet: it answers "not cleaned" for every file — what a format it does not handle gets — so
     * nothing can leave described as cleaned before the engine exists.
     */
    @Suppress("UnusedParameter")
    fun plan(source: ScrubSource): Outcome<ScrubAnswer> = Outcome.Ok(ScrubAnswer.NotCleaned)

    /**
     * Streams [source] into [sink] front to back with [plan]'s edits applied. A failed read is returned as
     * the source reported it; what reached [sink] by then is the caller's to discard.
     *
     * Not built yet, and unreachable until it is: [plan] never answers "cleanable" before then.
     */
    @Suppress("UnusedParameter")
    fun apply(
        plan: ScrubPlan,
        source: ScrubSource,
        sink: RawSink,
    ): Outcome<Unit> = Outcome.Ok(Unit)
}
