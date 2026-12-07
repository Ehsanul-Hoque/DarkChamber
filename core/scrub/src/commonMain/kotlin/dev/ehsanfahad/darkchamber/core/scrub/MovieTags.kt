package dev.ehsanfahad.darkchamber.core.scrub

/**
 * The kinds of detail a movie's metadata box holds — read only to name them; the box is freed whatever it holds. A
 * box whose inside is damaged is [ScrubCategory.Other], never a reason to refuse the file.
 *
 * - **User data** (`udta`): each atom by its type ([ATOM_CATEGORIES]); an XMP atom (`XMP_`) by [xmpCategories]; a
 *   metadata box inside it as below; `free` and `skip` nothing; any other atom Other.
 * - **Metadata** (`meta`, in MP4's full-box form or QuickTime's without version and flags): QuickTime keys (`keys`)
 *   each by its name ([keyCategory]); an item list (`ilst`) by its items' types as above — unless the handler is
 *   `mdta`, whose items are numbered by the keys and so already reported; the handler nothing; anything else Other.
 * - **XMP** (`uuid`): by [xmpCategories].
 *
 * A key list or XMP packet larger than [ScrubLimits.maxRead] is not read: it is Other. Every array read for this is
 * zeroed after.
 */
internal fun ScrubReader.tagCategories(
    box: Box,
    depth: Int,
): Set<ScrubCategory> =
    try {
        when (box.type) {
            UDTA -> userData(box, depth)
            META -> metadata(box, depth)
            else -> xmp(box.bodyStart, box.end)
        }
    } catch (problem: ScrubProblem) {
        if (problem.reason != CouldNotCleanReason.Malformed) throw problem
        setOf(ScrubCategory.Other)
    }

private fun ScrubReader.userData(
    udta: Box,
    depth: Int,
): Set<ScrubCategory> =
    boxes(udta.bodyStart, udta.end, depth + 1, zeroWordEnds = true)
        .flatMap { atom ->
            when (atom.type) {
                META -> metadata(atom, depth + 1)
                XMP_ATOM -> xmp(atom.bodyStart, atom.end)
                in NOTHING -> emptySet()
                else -> setOf(atomCategory(atom.type))
            }
        }.toSet()

private fun ScrubReader.metadata(
    meta: Box,
    depth: Int,
): Set<ScrubCategory> {
    // QuickTime's form starts with the handler; MP4's with a version and flags first.
    val quickTime = fourCc(bytes(meta.bodyStart + U32_BYTES, FOUR_CC_BYTES), 0) == HDLR
    val children = boxes(meta.bodyStart + if (quickTime) 0 else FULL_BOX, meta.end, depth + 1)
    val handler = children.firstOrNull { it.type == HDLR }?.let { handlerType(it) }
    return children
        .flatMap { child ->
            when (child.type) {
                KEYS -> keyList(child)
                ILST -> if (handler == KEYED) emptySet() else items(child, depth + 1)
                HDLR, in NOTHING -> emptySet()
                else -> setOf(ScrubCategory.Other)
            }
        }.toSet()
}

private fun ScrubReader.items(
    ilst: Box,
    depth: Int,
): Set<ScrubCategory> = boxes(ilst.bodyStart, ilst.end, depth + 1).map { atomCategory(it.type) }.toSet()

/** A key list (`keys`): a full box, a 32-bit count, then each key's 32-bit size, namespace and name. */
private fun ScrubReader.keyList(keys: Box): Set<ScrubCategory> =
    read(keys.bodyStart, keys.end) { data ->
        val found = mutableSetOf<ScrubCategory>()
        var at = FULL_BOX + U32_BYTES
        ensureWellFormed(data.size >= at)
        repeat(u32(data, FULL_BOX).toInt()) {
            ensureWellFormed(at + KEY_HEADER <= data.size)
            val size = u32(data, at)
            ensureWellFormed(size >= KEY_HEADER && size <= data.size - at)
            found += keyCategory(data.decodeToString(at + KEY_HEADER, at + size.toInt()))
            at += size.toInt()
        }
        found
    }

private fun ScrubReader.xmp(
    start: Long,
    end: Long,
): Set<ScrubCategory> = read(start, end, ::xmpCategories)

/** [block] over the bytes from [start] to [end], zeroed after; Other unread when they are more than a plan may read. */
private fun ScrubReader.read(
    start: Long,
    end: Long,
    block: (ByteArray) -> Set<ScrubCategory>,
): Set<ScrubCategory> {
    if (end - start > limits.maxRead) return setOf(ScrubCategory.Other)
    val data = bytes(start, (end - start).toInt())
    return try {
        block(data)
    } finally {
        data.fill(0)
    }
}

private fun atomCategory(type: String): ScrubCategory = ATOM_CATEGORIES[type] ?: ScrubCategory.Other

/** A QuickTime key's category, by its name (QuickTime File Format, "Metadata Keys"; Android's recorder's own). */
private fun keyCategory(key: String): ScrubCategory =
    when {
        key.startsWith("$APPLE.location.") -> ScrubCategory.Location
        key in KEYS_CAMERA -> ScrubCategory.CameraMakeModel
        key in KEYS_SOFTWARE -> ScrubCategory.Software
        key == "$APPLE.creationdate" -> ScrubCategory.DateTaken
        key in KEYS_OWNER -> ScrubCategory.OwnerSerial
        else -> ScrubCategory.Other
    }

private const val APPLE = "com.apple.quicktime"
private val KEYS_CAMERA = setOf("$APPLE.make", "$APPLE.model", "com.android.manufacturer", "com.android.model")
private val KEYS_SOFTWARE = setOf("$APPLE.software", "com.android.version")
private val KEYS_OWNER = setOf("$APPLE.author", "$APPLE.artist", "$APPLE.copyright")

/** QuickTime's text atoms start with the copyright sign (0xA9), written by code so the source stays plain. */
private val C = Char(0xA9)

/**
 * User data and item list atoms the scrubber names (QuickTime File Format, "User Data Text Strings"; 3GPP TS 26.244
 * §8; the iTunes-style item list); any other is Other.
 */
private val ATOM_CATEGORIES =
    mapOf(
        "${C}xyz" to ScrubCategory.Location,
        "loci" to ScrubCategory.Location,
        "${C}mak" to ScrubCategory.CameraMakeModel,
        "${C}mod" to ScrubCategory.CameraMakeModel,
        "${C}day" to ScrubCategory.DateTaken,
        "date" to ScrubCategory.DateTaken,
        "${C}swr" to ScrubCategory.Software,
        "${C}too" to ScrubCategory.Software,
        "${C}ART" to ScrubCategory.OwnerSerial,
        "${C}cpy" to ScrubCategory.OwnerSerial,
        "auth" to ScrubCategory.OwnerSerial,
        "slno" to ScrubCategory.OwnerSerial,
    )

/** Boxes that hold no detail: padding. */
private val NOTHING = setOf("free", "skip")

private const val UDTA = "udta"
private const val META = "meta"
private const val HDLR = "hdlr"
private const val KEYS = "keys"
private const val ILST = "ilst"
private const val XMP_ATOM = "XMP_"

/** The handler of a metadata box whose items are named by its key list. */
private const val KEYED = "mdta"

/** A key's 32-bit size and 32-bit namespace, before its name. */
private const val KEY_HEADER = 8
