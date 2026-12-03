package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome

/**
 * The bytes the scrubber reads: a file of known [length], read at any position.
 *
 * The scrubber holds no key and opens no file, so whoever owns the bytes adapts them to this — the vault's
 * range reader on export, a picked file in the standalone tool later. A failed read is an [Outcome.Err]
 * the scrubber hands back unchanged, so a lock or an integrity failure reaches the caller as itself and is
 * never mistaken for a file that could not be cleaned.
 */
interface ScrubSource {
    /** The file's size in bytes. */
    val length: Long

    /**
     * Copies up to [size] bytes from [position] into [into] at [offset] and returns how many it copied —
     * possibly fewer than asked — or [END] when [position] is at or past [length].
     */
    fun readAt(
        position: Long,
        into: ByteArray,
        offset: Int,
        size: Int,
    ): Outcome<Int>

    companion object {
        /** What [readAt] returns at or past the end. */
        const val END: Int = -1
    }
}
