package dev.ehsanfahad.darkchamber.core.scrub

/**
 * Plans a HEIF image's cleaning (ISO/IEC 23008-12) **in place**: item locations (`iloc`) are absolute byte
 * positions, so nothing may change size. The top-level `meta`'s item list (`iinf`) names the metadata items — an
 * `Exif` item, and a `mime` item whose content type is XMP's (`application/rdf+xml`) — and `iloc` says where their
 * bytes are, in the file or in `meta`'s `idat`. Each is overwritten with a payload of the same length. Everything
 * else, the picture's own properties included (its turn is the `irot` property), stays as it is — so a top-level box
 * outside [HEIF_TOP_LEVEL] (a motion photo's video, a `uuid` box) makes the file [CouldNotCleanReason.UnknownBlock].
 *
 * Only the item list and `iloc` are read, and each metadata item's data; never the picture.
 */
internal fun ScrubReader.planHeif(): ScrubPlan {
    val top = boxes(0, length, depth = 0)
    refuseUnknownBoxes(top, HEIF_TOP_LEVEL)
    // Recognition has already required a `meta` with an `iinf`; these refusals keep this function safe on its own.
    val meta = top.firstOrNull { it.type == META }.orMalformed()
    val children = boxes(meta.bodyStart + FULL_BOX, meta.end, depth = 1)
    val wanted = metadataItems(children.firstOrNull { it.type == IINF }.orMalformed())
    val locations =
        itemLocations(
            children.firstOrNull { it.type == ILOC }.orMalformed(),
            children.firstOrNull { it.type == IDAT },
            wanted.keys,
        )
    val edits = mutableListOf<ScrubEdit>()
    val categories = mutableSetOf<ScrubCategory>()
    var total = 0L
    wanted.forEach { (id, kind) ->
        val ranges = locations[id].orMalformed()
        // Each replacement is as long as its item, so the items together are held to what a plan may read.
        total += ranges.sumOf { (start, end) -> end - start }
        if (total > limits.maxRead) throw ScrubProblem(CouldNotCleanReason.LimitExceeded)
        val overwrite = overwrite(kind, ranges)
        categories += overwrite.categories
        var from = 0
        ranges.forEach { (start, end) ->
            val size = (end - start).toInt()
            edits += ScrubEdit(start, end, overwrite.replacement.copyOfRange(from, from + size))
            from += size
        }
    }
    val ordered = edits.sortedBy { it.start }
    // Two items over the same bytes: no reader could make sense of both.
    ordered.zipWithNext().forEach { (a, b) -> ensureWellFormed(b.start >= a.end) }
    return ScrubPlan(ScrubFormat.Heif, ordered, categories)
}

/**
 * The metadata items `iinf` names, by item id: `infe` entries of version 2 or 3 (older ones carry no item type)
 * whose type is `Exif`, or `mime` with XMP's content type.
 */
private fun ScrubReader.metadataItems(iinf: Box): Map<Long, MetadataItem> {
    val countSize = if (version(iinf) == 0) U16_BYTES else U32_BYTES
    return boxes(iinf.bodyStart + FULL_BOX + countSize, iinf.end, depth = 2)
        .filter { it.type == INFE && version(it) >= ITEM_TYPE_VERSION }
        .mapNotNull { infe ->
            val kind = metadataItem(infe) ?: return@mapNotNull null
            itemId(infe.bodyStart, wide = version(infe) > ITEM_TYPE_VERSION) to kind
        }.toMap()
}

/** What an `infe` entry of version 2 or 3 names: Exif, XMP, or something the scrubber leaves alone. */
private fun ScrubReader.metadataItem(infe: Box): MetadataItem? {
    val idSize = if (version(infe) > ITEM_TYPE_VERSION) U32_BYTES else U16_BYTES
    val typeAt = infe.bodyStart + FULL_BOX + idSize + PROTECTION_INDEX
    return when (fourCc(bytes(typeAt, FOUR_CC_BYTES), 0)) {
        EXIF_ITEM -> MetadataItem.Exif
        MIME_ITEM -> if (contentType(typeAt + FOUR_CC_BYTES, infe.end) == XMP_CONTENT_TYPE) MetadataItem.Xmp else null
        else -> null
    }
}

/**
 * A `mime` entry's content type: the string after the item's name and its NUL, up to the next NUL or the entry's
 * end, or null when no NUL ends the name. (A type the entry ends without its NUL is still read: taking such an item
 * for XMP only cleans more.)
 */
private fun ScrubReader.contentType(
    from: Long,
    end: Long,
): String? {
    val size = end - from
    if (size > limits.maxRead) throw ScrubProblem(CouldNotCleanReason.LimitExceeded)
    return bytes(from, size.toInt()).decodeToString().split(Char(0)).getOrNull(1)
}

/**
 * Where each of [wanted]'s items lies, as absolute (start, end) ranges in the order `iloc` lists its extents
 * (ISO/IEC 14496-12 §8.11.3, versions 0–2). An item must be in this file (data reference 0), in the file itself
 * (construction method 0) or in `meta`'s `idat` (1) — one built from another item (2) cannot be overwritten in
 * place — and each extent must lie inside what holds it. An extent length of 0 means "to the end", which for a
 * metadata item would run over whatever follows it, so it is refused too.
 */
private fun ScrubReader.itemLocations(
    iloc: Box,
    idat: Box?,
    wanted: Set<Long>,
): Map<Long, List<Pair<Long, Long>>> {
    val size = iloc.end - iloc.bodyStart
    if (size > limits.maxRead) throw ScrubProblem(CouldNotCleanReason.LimitExceeded)
    val fields = Fields(bytes(iloc.bodyStart, size.toInt()))
    val version = fields.take(1).toInt()
    ensureWellFormed(version <= MAX_ILOC_VERSION)
    fields.take(FLAGS)
    val sizes = fields.take(U16_BYTES).toInt()
    val offsetSize = sizes shr NIBBLE * 3
    val lengthSize = (sizes shr NIBBLE * 2) and NIBBLE_MASK
    val baseSize = (sizes shr NIBBLE) and NIBBLE_MASK
    val indexSize = if (version == 0) 0 else sizes and NIBBLE_MASK
    ensureWellFormed(listOf(offsetSize, lengthSize, baseSize, indexSize).all { it in FIELD_SIZES })
    val idSize = if (version == WIDE_ILOC_VERSION) U32_BYTES else U16_BYTES
    val found = mutableMapOf<Long, List<Pair<Long, Long>>>()
    for (i in 0 until fields.take(idSize)) {
        countPart()
        val id = fields.take(idSize)
        val method = if (version == 0) FILE_OFFSET else fields.take(U16_BYTES).toInt() and NIBBLE_MASK
        val reference = fields.take(U16_BYTES)
        val base = fields.take(baseSize)
        val extents =
            (0 until fields.take(U16_BYTES)).map {
                // Counted too: with fields of size 0 an extent takes no room, so the box's size cannot bound them.
                countPart()
                fields.take(indexSize)
                base + fields.take(offsetSize) to fields.take(lengthSize)
            }
        if (id in wanted) found[id] = placed(extents, method, reference, idat)
    }
    return found
}

/** [extents] (offset, length) of an item made by [method] from data [reference], as absolute (start, end). */
private fun ScrubReader.placed(
    extents: List<Pair<Long, Long>>,
    method: Int,
    reference: Long,
    idat: Box?,
): List<Pair<Long, Long>> {
    ensureWellFormed(reference == 0L)
    val (from, until) =
        when (method) {
            FILE_OFFSET -> 0L to length
            IDAT_OFFSET -> idat.orMalformed().let { it.bodyStart to it.end }
            else -> throw ScrubProblem(CouldNotCleanReason.Malformed)
        }
    return extents.map { (offset, size) ->
        ensureWellFormed(size > 0 && offset >= 0 && offset <= until - from - size)
        from + offset to from + offset + size
    }
}

/** Reads big-endian fields one after another from [bytes]; one running past the end is malformed. */
private class Fields(
    private val bytes: ByteArray,
) {
    private var at = 0

    /** The next [width]-byte unsigned number (0 for a width of 0, as `iloc` uses for an absent field). */
    fun take(width: Int): Long {
        ensureWellFormed(at + width <= bytes.size)
        return bigEndian(bytes, at, width).also { at += width }
    }
}

/**
 * The top-level boxes a HEIF image may hold and still be cleaned: its brands, its `meta` (the items, which the plan
 * reads), the picture's data, and padding. Anything else — a Samsung motion photo's `mpvd` video, a `uuid` box — is
 * [CouldNotCleanReason.UnknownBlock].
 */
private val HEIF_TOP_LEVEL = setOf("ftyp", "meta", "mdat", "free", "skip")

private const val META = "meta"
private const val IINF = "iinf"
private const val INFE = "infe"
private const val ILOC = "iloc"
private const val IDAT = "idat"
private const val EXIF_ITEM = "Exif"
private const val MIME_ITEM = "mime"
private const val XMP_CONTENT_TYPE = "application/rdf+xml"

/** `iloc` versions 0–2; 2 widens item ids and the item count to 32 bits. */
private const val MAX_ILOC_VERSION = 2
private const val WIDE_ILOC_VERSION = 2

/** A full box's flags, after its version byte. */
private const val FLAGS = 3

/** The widths `iloc` allows for its offset, length, base offset and index fields. */
private val FIELD_SIZES = setOf(0, 4, 8)
private const val NIBBLE = 4
private const val NIBBLE_MASK = 0xF

/** `iloc` construction methods: an offset in the file, an offset in `idat`. */
private const val FILE_OFFSET = 0
private const val IDAT_OFFSET = 1
