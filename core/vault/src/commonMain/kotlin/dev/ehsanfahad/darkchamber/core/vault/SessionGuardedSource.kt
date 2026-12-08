package dev.ehsanfahad.darkchamber.core.vault

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSource

/**
 * Raised when a read is attempted after the operation behind it should have stopped — the session
 * was locked, or the caller cancelled. Internal: it never escapes `VaultObjects`, which turns it
 * into an `Outcome` — [VaultError.Stopped] on every read path ([stoppedNamed]).
 */
internal class OperationStoppedException : IOException("the vault operation was stopped mid-stream")

/**
 * This outcome with a stop the codec reported as `Io(OperationStoppedException)` — it turns every exception it meets
 * into `Io` — named [VaultError.Stopped], so a caller can tell a lock or a cancel from a failed disk. Any other
 * outcome as it is.
 */
internal fun <T> Outcome<T>.stoppedNamed(): Outcome<T> =
    if (this is Outcome.Err && (error as? VaultError.Io)?.cause is OperationStoppedException) {
        Outcome.Err(VaultError.Stopped)
    } else {
        this
    }

/**
 * A [RawSource] that stops feeding a stream once [shouldContinue] says the work behind it is over.
 *
 * Encrypting a large file is a blocking, non-cancellable stretch of work: the codec reads its
 * payload twice, a chunk at a time, and cancelling the coroutine around it cannot interrupt that.
 * On a phone a 200 MB import is tens of seconds — so without a check the app would keep encrypting
 * long after the user locked, or long after they tapped cancel.
 *
 * Both reasons ride one predicate deliberately. They want identical behaviour — stop now, leave
 * nothing behind — and a second mechanism would be a second cleanup path to keep correct.
 *
 * Guarding the *source* rather than the codec keeps the check where the loop already is, and needs
 * `core:crypto` to know nothing about sessions. The codec buffers its input, so it pulls from here
 * once per segment refill — kilobytes of work, finer than the chunk size — which is the granularity
 * an abort lands within. The throw unwinds through the atomic object write, which deletes its temp
 * file, so an aborted import leaves nothing behind.
 *
 * It guards the other direction too: every whole-file read (`VaultObjects.openObject` — the viewer's
 * reads and an export's write) decrypts through one. There a lock or the caller's stop ends the decrypt
 * at the next refill, inside the chunk being read and so before its plaintext is released — a chunk
 * is handed over only after its tag checks — and the read answers [VaultError.Stopped].
 *
 * The check is cooperative and advisory — `VaultSession` still enforces its own closed state on
 * every operation, so the worst a race costs is finishing one more chunk.
 */
internal class SessionGuardedSource(
    private val delegate: RawSource,
    private val shouldContinue: () -> Boolean,
) : RawSource {
    override fun readAtMostTo(
        sink: Buffer,
        byteCount: Long,
    ): Long {
        if (!shouldContinue()) throw OperationStoppedException()
        return delegate.readAtMostTo(sink, byteCount)
    }

    override fun close() = delegate.close()
}
