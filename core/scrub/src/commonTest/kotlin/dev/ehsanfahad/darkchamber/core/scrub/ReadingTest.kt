package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * [reading]: whatever a format's walk throws, a plan answers — couldn't clean for a structure the walk could not
 * follow, the source's own error for a read it refused. An index or argument error is what an unchecked offset or
 * size in an untrusted file turns into; it means the walk met a structure it did not expect, never a crash.
 */
class ReadingTest {
    private val malformed = Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.Malformed))

    private fun answerWhen(thrown: Throwable): Outcome<ScrubAnswer> =
        reading(ArraySource(ByteArray(8)), ScrubLimits(), onProblem = { ScrubAnswer.CouldNotClean(it) }) {
            throw thrown
        }

    @Test
    fun `an index error in a walk is a structure that could not be cleaned`() {
        assertEquals(malformed, answerWhen(IndexOutOfBoundsException("offset past the block")))
    }

    @Test
    fun `an argument error in a walk is a structure that could not be cleaned`() {
        assertEquals(malformed, answerWhen(IllegalArgumentException("negative size")))
    }

    @Test
    fun `a cancellation is not taken for a damaged structure`() {
        assertFailsWith<CancellationException> { answerWhen(CancellationException("the screen went")) }
    }

    @Test
    fun `a plan whose walk meets an index error could not be cleaned`() {
        // A JPEG's first three bytes let recognition through; the walk's first read past them throws, as a walk
        // would on an offset it took from the file unchecked.
        assertEquals(malformed, Scrubber.plan(ThrowingSource(Fixtures.bytes("photo.jpg"), from = 3), ScrubLimits()))
    }

    @Test
    fun `recognition that meets an index error could not be cleaned`() {
        assertEquals(malformed, Scrubber.plan(ThrowingSource(Fixtures.bytes("photo.jpg"), from = 0), ScrubLimits()))
    }

    @Test
    fun `a read the source refuses is still the source's own error`() {
        val locked = VaultError.Stopped
        val answer =
            Scrubber.plan(ArraySource(Fixtures.bytes("photo.jpg"), failFrom = 3, failure = locked), ScrubLimits())
        assertEquals(Outcome.Err(locked), answer)
    }

    /** [bytes] as a source whose reads from [from] on throw an index error. */
    private class ThrowingSource(
        private val bytes: ByteArray,
        private val from: Long,
    ) : ScrubSource {
        private val inner = ArraySource(bytes)

        override val length: Long = bytes.size.toLong()

        override fun readAt(
            position: Long,
            into: ByteArray,
            offset: Int,
            size: Int,
        ): Outcome<Int> {
            if (position >= from) throw IndexOutOfBoundsException("read at $position")
            return inner.readAt(position, into, offset, size)
        }
    }
}
