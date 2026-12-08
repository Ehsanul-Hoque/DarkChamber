package dev.ehsanfahad.darkchamber.feature.vault.presentation

import kotlinx.coroutines.Job
import kotlinx.io.Buffer
import kotlinx.io.RawSink
import kotlin.coroutines.cancellation.CancellationException

/**
 * A sink for a whole-file read that refuses every write once [reading] — the coroutine doing the read —
 * is no longer active. A vault read is a blocking call a cancel cannot interrupt. The vault stops it on a
 * lock by itself; a swipe away is this screen's own reason to stop, and every chunk the read decrypts is
 * written here, so the first write after the swipe throws, the decrypt stops within a chunk, and the
 * item's key is let go — rather than the rest of the file being decrypted for a page nobody is on.
 */
internal class StopsWhenCancelled(
    private val reading: Job,
    private val into: RawSink,
) : RawSink {
    override fun write(
        source: Buffer,
        byteCount: Long,
    ) {
        // A cancellation, so a caller that sees it rethrows it; the codec, which catches everything,
        // turns it into an error and stops.
        if (!reading.isActive) throw CancellationException("the read was abandoned")
        into.write(source, byteCount)
    }

    override fun flush() = into.flush()

    /** The caller owns [into]; closing this does not close it. */
    override fun close() = Unit
}
