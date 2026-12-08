package dev.ehsanfahad.darkchamber.core.scrub

/**
 * One box of an ISO base media file (MP4, QuickTime, HEIF — ISO/IEC 14496-12 §4.2): its four-character
 * [type], where it starts, how long its header is, and where it ends. Its body runs from [bodyStart] to [end].
 */
internal class Box(
    val type: String,
    val start: Long,
    val headerSize: Int,
    val end: Long,
) {
    val bodyStart: Long get() = start + headerSize

    override fun toString(): String = "$type@$start..$end"
}

/**
 * The boxes laid end to end from [start] to [end] at nesting [depth] (0 = the top level). Sizes follow the
 * standard: 1 means a 64-bit size follows the type, 0 means the box runs to [end], and a `uuid` box carries a
 * 16-byte extended type after it. A box shorter than its own header, or reaching past [end], is
 * [CouldNotCleanReason.Malformed]; nesting past [ScrubLimits.maxDepth] or more boxes than
 * [ScrubLimits.maxParts] is [CouldNotCleanReason.LimitExceeded].
 *
 * With [zeroWordEnds], a 32-bit zero filling the last four bytes ends the list instead — QuickTime allows one at the
 * end of a user data list (QuickTime File Format, "User Data Atoms").
 */
internal fun ScrubReader.boxes(
    start: Long,
    end: Long,
    depth: Int,
    zeroWordEnds: Boolean = false,
): List<Box> {
    if (depth > limits.maxDepth) throw ScrubProblem(CouldNotCleanReason.LimitExceeded)
    val found = mutableListOf<Box>()
    var position = start
    while (position < end) {
        if (zeroWordEnds && end - position == U32_BYTES.toLong() && u32(bytes(position, U32_BYTES), 0) == 0L) break
        countPart()
        found += boxAt(position, end)
        position = found.last().end
    }
    return found
}

/**
 * Refuses a file whose top level holds a box not in [known] as [CouldNotCleanReason.UnknownBlock]: a cleaner
 * changes only the boxes it knows, so any other box would leave as it is in a file described as cleaned — a
 * motion photo's video, a vendor's or a content-credentials `uuid` box, each with details of its own.
 */
internal fun refuseUnknownBoxes(
    boxes: List<Box>,
    known: Set<String>,
) {
    if (boxes.any { it.type !in known }) throw ScrubProblem(CouldNotCleanReason.UnknownBlock)
}

/** The box whose header starts at [position], which must end by [end]. */
private fun ScrubReader.boxAt(
    position: Long,
    end: Long,
): Box {
    // No separate "is there room for the header" check: the last check below refuses any box whose header does
    // not fit before [end] (its size must be at least the header and at most the room left), and a header read
    // past the end of the file is refused by the read itself.
    val basic = bytes(position, BOX_HEADER)
    val type = fourCc(basic, U32_BYTES)
    var header = BOX_HEADER
    val size =
        when (val small = u32(basic, 0)) {
            LARGE_SIZE -> {
                header += U64_BYTES
                u64(bytes(position + BOX_HEADER, U64_BYTES), 0)
            }

            TO_THE_END -> {
                end - position
            }

            else -> {
                small
            }
        }
    if (type == "uuid") header += UUID_FIELD
    // A 64-bit size past Long.MAX_VALUE reads as negative, so it is refused here with the rest.
    ensureWellFormed(size >= header && size <= end - position)
    return Box(type, position, header, position + size)
}

/** A box header's 32-bit size and four-character type. */
internal const val BOX_HEADER = U32_BYTES + FOUR_CC_BYTES

/** A `uuid` box's extended type, after its basic header. */
internal const val UUID_FIELD = 16

/** A 32-bit size of 1: a 64-bit size follows the type. */
private const val LARGE_SIZE = 1L

/** A 32-bit size of 0: the box runs to the end of what holds it. */
private const val TO_THE_END = 0L
