package dev.ehsanfahad.darkchamber.core.scrub

/**
 * Plans a movie's cleaning — MP4, QuickTime, and MP4-family audio (ISO/IEC 14496-12, QuickTime File Format) —
 * **in place**: chunk offsets (`stco`, `co64`) are absolute byte positions, so nothing may change size.
 *
 * - User data (`udta`) and metadata (`meta`) boxes — at the top level, in `moov` and in each track — become `free`
 *   boxes of the same size with everything after their size zeroed. So do XMP's `uuid` boxes.
 * - The creation and modification times in the movie header (`mvhd`) and each track's (`tkhd`) and media's (`mdhd`)
 *   header are zeroed. Everything else in those headers stays — a track's matrix, which turns the picture, included.
 * - Any other `uuid` box at the top level, in `moov` or in a track is [CouldNotCleanReason.UnknownBlock]: no reader
 *   needs it to play the file, but the scrubber cannot say what it holds (a raw photo in a movie's shape keeps its
 *   maker notes, location included, in such boxes).
 * - A top-level box of any type not in [MOVIE_TOP_LEVEL] is [CouldNotCleanReason.UnknownBlock] too: it would leave
 *   unchanged in a file described as cleaned.
 *
 * Categories: each freed box's tags ([tagCategories]), and Date taken when a header's times were set.
 *
 * Only `moov`'s structure is read, never the samples. A file with no movie header, a track without its header or
 * media box, or a media box without its header or handler, is malformed: the scrubber cannot tell what it holds.
 */
internal fun ScrubReader.planMovie(): ScrubPlan {
    val top = boxes(0, length, depth = 0)
    refuseUnknownBoxes(top, MOVIE_TOP_LEVEL)
    val movies = top.filter { it.type == MOOV }
    // Two movie boxes: a player reads one, and the other would leave uncleaned.
    ensureWellFormed(movies.size == 1)
    val found = MovieFindings()
    top.forEach { metadataBox(it, depth = 0, found) }
    val children = boxes(movies.single().bodyStart, movies.single().end, depth = 1)
    headerTimes(children.firstOrNull { it.type == MVHD }.orMalformed(), found)
    children.forEach { child ->
        if (child.type == TRAK) track(child, found) else metadataBox(child, depth = 1, found)
    }
    return found.plan()
}

/** What a movie's plan has found so far: its edits and the kinds of detail they remove. */
private class MovieFindings {
    val edits = mutableListOf<ScrubEdit>()
    val categories = mutableSetOf<ScrubCategory>()

    // No overlap check, unlike HEIF's items: every freed box is a sibling of the others or in another subtree, and the
    // header times sit inside headers that are never freed — and apply refuses overlapping edits anyway.
    fun plan(): ScrubPlan = ScrubPlan(ScrubFormat.Movie, edits.sortedBy { it.start }, categories)
}

/**
 * Reads one track: its header's and its media header's times, and its own metadata boxes. A track that carries
 * details over time — by its handler or by any of its sample descriptions — is
 * [CouldNotCleanReason.TimedMetadataTrack]: those details are in its samples, which cleaning in place cannot reach.
 */
private fun ScrubReader.track(
    trak: Box,
    found: MovieFindings,
) {
    val children = boxes(trak.bodyStart, trak.end, depth = 2)
    headerTimes(children.firstOrNull { it.type == TKHD }.orMalformed(), found)
    val mdia = children.firstOrNull { it.type == MDIA }.orMalformed()
    val media = boxes(mdia.bodyStart, mdia.end, depth = 3)
    headerTimes(media.firstOrNull { it.type == MDHD }.orMalformed(), found)
    val handler = handlerType(media.firstOrNull { it.type == HDLR }.orMalformed())
    if (handler in TIMED_HANDLERS) throw ScrubProblem(CouldNotCleanReason.TimedMetadataTrack)
    val minf = media.firstOrNull { it.type == MINF }.orMalformed()
    val stbl = boxes(minf.bodyStart, minf.end, depth = 4).firstOrNull { it.type == STBL }.orMalformed()
    val stsd = boxes(stbl.bodyStart, stbl.end, depth = 5).firstOrNull { it.type == STSD }.orMalformed()
    // The sample descriptions follow the full box header and a 32-bit count.
    val entries = boxes(stsd.bodyStart + FULL_BOX + U32_BYTES, stsd.end, depth = 6)
    if (entries.any { it.type in TIMED_ENTRIES }) throw ScrubProblem(CouldNotCleanReason.TimedMetadataTrack)
    children.forEach { metadataBox(it, depth = 2, found) }
}

/** A handler box's (`hdlr`) handler type: after its version and flags and a 32-bit `pre_defined` field. */
internal fun ScrubReader.handlerType(hdlr: Box): String =
    fourCc(bytes(hdlr.bodyStart + FULL_BOX + U32_BYTES, FOUR_CC_BYTES), 0)

/**
 * Frees [box], found at [depth], when it holds metadata, and names what it held; refuses a `uuid` box that is not
 * XMP's; leaves any other box alone.
 */
private fun ScrubReader.metadataBox(
    box: Box,
    depth: Int,
    found: MovieFindings,
) {
    if (box.type == UUID && !bytes(box.bodyStart - UUID_FIELD, UUID_FIELD).contentEquals(XMP_UUID)) {
        throw ScrubProblem(CouldNotCleanReason.UnknownBlock)
    }
    if (box.type in METADATA_BOXES) {
        found.categories += tagCategories(box, depth)
        found.edits += freed(box)
    }
}

/**
 * [box] made a `free` box of the same size: its type replaced, and everything after its size field — a 64-bit size
 * is kept — zeroed, in pieces no longer than [Scrubber.COPY_BUFFER] so a large box costs no more memory than a small
 * one. The full pieces share one array of zeros, which nothing writes to.
 */
private fun freed(box: Box): List<ScrubEdit> {
    val sizeField = box.headerSize - if (box.type == UUID) UUID_FIELD else 0
    val edits = mutableListOf(ScrubEdit(box.start + U32_BYTES, box.start + BOX_HEADER, FREE))
    val zeros = ByteArray(Scrubber.COPY_BUFFER)
    var from = box.start + sizeField
    while (from < box.end) {
        val size = minOf(box.end - from, zeros.size.toLong()).toInt()
        edits += ScrubEdit(from, from + size, if (size == zeros.size) zeros else ByteArray(size))
        from += size
    }
    return edits
}

/**
 * Zeroes the creation and modification times of a movie, track or media header — 32 bits each in version 0, 64 in
 * version 1, right after the version and flags — when they are not zero already, which also says when it was made.
 */
private fun ScrubReader.headerTimes(
    header: Box,
    found: MovieFindings,
) {
    val version = version(header)
    ensureWellFormed(version <= 1)
    val width = if (version == 1) 2 * U64_BYTES else 2 * U32_BYTES
    ensureWellFormed(header.end - header.bodyStart >= FULL_BOX + width)
    val at = header.bodyStart + FULL_BOX
    if (bytes(at, width).any { it != 0.toByte() }) {
        found.edits += ScrubEdit(at, at + width, ByteArray(width))
        found.categories += ScrubCategory.DateTaken
    }
}

private const val MOOV = "moov"
private const val MVHD = "mvhd"
private const val TRAK = "trak"
private const val TKHD = "tkhd"
private const val MDIA = "mdia"
private const val MDHD = "mdhd"
private const val HDLR = "hdlr"
private const val MINF = "minf"
private const val STBL = "stbl"
private const val STSD = "stsd"
private const val UDTA = "udta"
private const val META = "meta"
private const val UUID = "uuid"

private val FREE = "free".encodeToByteArray()

/** The boxes a plan frees: user data, metadata, and (XMP's own) `uuid`. */
private val METADATA_BOXES = setOf(UDTA, META, UUID)

/**
 * The top-level boxes a movie may hold and still be cleaned: its brands and movie, the media data, padding
 * (`free`, `skip`, QuickTime's `wide`), QuickTime's preview pointer (`pnot`), a fragmented file's fragments and
 * their indexes (`moof`, `mfra`, `sidx`, `styp`) and its producer reference time (`prft`, kept — a wall-clock time),
 * and the metadata boxes the plan frees or refuses ([METADATA_BOXES]). Anything else is
 * [CouldNotCleanReason.UnknownBlock].
 */
private val MOVIE_TOP_LEVEL =
    setOf(
        "ftyp",
        MOOV,
        "mdat",
        "free",
        "skip",
        "wide",
        "pnot",
        "moof",
        "mfra",
        "sidx",
        "styp",
        "prft",
    ) + METADATA_BOXES

/**
 * Handlers of tracks that carry details over time: timed metadata (ISO/IEC 14496-12 §12.3), and QuickTime's
 * timecode, whose samples hold the time of day a recording started.
 */
private val TIMED_HANDLERS = setOf("meta", "tmcd")

/**
 * Sample descriptions of such tracks, whatever handler they sit under: GoPro's GPMF (`gpmd`), Google's camera motion
 * metadata (`camm`), Apple's boxed metadata (`mebx`), ISO timed metadata in XML, text and URI form (`metx`, `mett`,
 * `urim`), and a timecode (`tmcd`).
 */
private val TIMED_ENTRIES = setOf("gpmd", "camm", "mebx", "metx", "mett", "urim", "tmcd")

/** XMP's extended type for a `uuid` box (XMP Specification Part 3 §1.1.4): BE7ACFCB-97A9-42E8-9C71-999491E3AFAC. */
private val XMP_UUID = "BE7ACFCB97A942E89C71999491E3AFAC".hexToByteArray()
