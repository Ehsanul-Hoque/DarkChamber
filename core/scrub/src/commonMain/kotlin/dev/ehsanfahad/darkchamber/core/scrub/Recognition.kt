package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome

/** What a file's bytes say it is, as far as cleaning goes. */
internal sealed interface Recognition {
    data class Is(
        val format: ScrubFormat,
    ) : Recognition

    /** Not a format the scrubber cleans. */
    data object NotCleaned : Recognition

    /** Looks like a format the scrubber cleans, but its structure is damaged or past a limit. */
    data class Damaged(
        val reason: CouldNotCleanReason,
    ) : Recognition
}

/**
 * Recognises [source]'s format from its bytes — never from a name or a MIME type, which can say anything.
 *
 * JPEG and PNG by their signatures. An ISO base media file by its structure, not by the brands its `ftyp` box
 * claims (brand lists are long, keep growing, and an AVIF lists a HEIF brand too): a top-level `moov` is a movie
 * or MP4-family audio; a top-level `meta` whose handler is `pict` is a HEIF image — unless its primary item is AV1
 * (AVIF), which is not cleaned. A file with both, or neither, is not cleaned.
 */
internal fun recognise(
    source: ScrubSource,
    limits: ScrubLimits = ScrubLimits(),
): Outcome<Recognition> =
    reading(source, limits, onProblem = { Recognition.Damaged(it) }) { reader ->
        val head = reader.bytes(0, minOf(reader.length, HEAD_BYTES.toLong()).toInt())
        when {
            head.startsWith(JPEG_SIGNATURE) -> Recognition.Is(ScrubFormat.Jpeg)
            head.startsWith(PNG_SIGNATURE) -> Recognition.Is(ScrubFormat.Png)
            head.size >= BOX_HEADER && fourCc(head, U32_BYTES) in FIRST_BOXES -> reader.isobmff()
            else -> Recognition.NotCleaned
        }
    }

/**
 * The boxes an MP4, QuickTime or HEIF file can start with. Anything else first — a JPEG 2000 or JPEG XL
 * signature box, or bytes that are no box at all — is a file the scrubber does not clean, never a damaged one.
 */
private val FIRST_BOXES = setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "pnot")

/** Movie, HEIF image or neither, from the top-level boxes. */
private fun ScrubReader.isobmff(): Recognition {
    val top = boxes(0, length, depth = 0)
    val movie = top.any { it.type == "moov" }
    val image = top.firstOrNull { it.type == "meta" }?.let { pictureItem(it) }
    return when {
        movie && image == null -> {
            Recognition.Is(ScrubFormat.Movie)
        }

        image != null && !movie -> {
            if (image == AV1_ITEM) Recognition.NotCleaned else Recognition.Is(ScrubFormat.Heif)
        }

        else -> {
            Recognition.NotCleaned
        }
    }
}

/** AVIF's image item type (AV1 Image File Format §2.1). */
private const val AV1_ITEM = "av01"

/**
 * The primary item's type when [meta] describes a picture (its handler is `pict`, ISO/IEC 23008-12 §6.2), or null
 * when it does not. A picture `meta` with no primary item, or one its item list does not name, is malformed.
 */
private fun ScrubReader.pictureItem(meta: Box): String? {
    val children = boxes(meta.bodyStart + FULL_BOX, meta.end, depth = 1)
    children
        .firstOrNull { it.type == "hdlr" }
        ?.takeIf { fourCc(bytes(it.bodyStart + FULL_BOX + PRE_DEFINED, FOUR_CC_BYTES), 0) == "pict" }
        ?: return null
    val pitm = children.firstOrNull { it.type == "pitm" }.orMalformed()
    val primary = itemId(pitm.bodyStart, wide = version(pitm) != 0)
    val iinf = children.firstOrNull { it.type == "iinf" }.orMalformed()
    val countSize = if (version(iinf) == 0) U16_BYTES else U32_BYTES
    return boxes(iinf.bodyStart + FULL_BOX + countSize, iinf.end, depth = 2)
        .filter { it.type == "infe" }
        .firstNotNullOfOrNull { infe -> itemType(infe, primary) }
        .orMalformed()
}

/** A full box's version: the first byte of its body. */
internal fun ScrubReader.version(box: Box): Int = bytes(box.bodyStart, 1)[0].toInt()

/** An item id after a full box header: 16 bits, or 32 when [wide]. */
internal fun ScrubReader.itemId(
    bodyStart: Long,
    wide: Boolean,
): Long =
    if (wide) {
        u32(bytes(bodyStart + FULL_BOX, U32_BYTES), 0)
    } else {
        u16(bytes(bodyStart + FULL_BOX, U16_BYTES), 0)
    }

/**
 * The item type an `infe` entry gives [wanted], or null when the entry is another item's. Versions 2 and 3 carry
 * an item type after the id and a 16-bit protection index (ISO/IEC 14496-12 §8.11.6) — a 16-bit id in version
 * 2, a 32-bit one in 3; older versions have none.
 */
private fun ScrubReader.itemType(
    infe: Box,
    wanted: Long,
): String? {
    val version = version(infe)
    val wide = version > ITEM_TYPE_VERSION
    val idSize = if (wide) U32_BYTES else U16_BYTES
    return if (version < ITEM_TYPE_VERSION || itemId(infe.bodyStart, wide) != wanted) {
        null
    } else {
        fourCc(bytes(infe.bodyStart + FULL_BOX + idSize + PROTECTION_INDEX, FOUR_CC_BYTES), 0)
    }
}

/** The first `infe` version with an item type. */
internal const val ITEM_TYPE_VERSION = 2

/** A full box's version and flags, before its fields (ISO/IEC 14496-12 §4.2). */
internal const val FULL_BOX = 4

/** `hdlr`'s `pre_defined` field, before the handler type. */
private const val PRE_DEFINED = 4

/** `infe`'s 16-bit protection index, between the item id and the item type. */
internal const val PROTECTION_INDEX = 2

/** Enough of the start of a file to read any signature or first box header the scrubber knows. */
private const val HEAD_BYTES = 16

/** SOI followed by the first marker's 0xFF (ITU T.81 B.1.1.3). */
private val JPEG_SIGNATURE = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())

/** The PNG signature (ISO/IEC 15948 §5.2). */
private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
    size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
