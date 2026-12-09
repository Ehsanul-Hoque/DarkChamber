package dev.ehsanfahad.darkchamber.core.storage

import kotlinx.io.files.Path

/**
 * The bytes free for this app on the volume holding [path], as the platform reports them, or `null` when it cannot
 * say. A reading taken before a write: never proof that the write will fit, only a reason to refuse one that won't.
 */
internal expect fun freeBytesAt(path: Path): Long?

/**
 * Room a share leaves free beyond its own copies, so the copies never fill the phone: other apps — the receiving one
 * included, which copies what it is handed — still have somewhere to write.
 */
internal const val SHARE_HEADROOM_BYTES: Long = 64L * 1024 * 1024

/**
 * Whether copies of [sizes] fit in [freeBytes] with [SHARE_HEADROOM_BYTES] to spare. Refuses whatever it cannot
 * answer for: a free size nobody could read, a negative size, a total too large to add up.
 */
internal fun fitsWithHeadroom(
    sizes: List<Long>,
    freeBytes: Long?,
): Boolean {
    if (freeBytes == null || sizes.any { it < 0 }) return false
    // The total so far, or null once it would pass Long's range.
    val needed =
        sizes.fold<Long, Long?>(SHARE_HEADROOM_BYTES) { total, size ->
            if (total == null || size > Long.MAX_VALUE - total) null else total + size
        }
    return needed != null && needed <= freeBytes
}
