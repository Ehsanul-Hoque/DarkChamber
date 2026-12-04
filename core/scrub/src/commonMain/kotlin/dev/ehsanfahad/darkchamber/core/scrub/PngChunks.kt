package dev.ehsanfahad.darkchamber.core.scrub

/**
 * The kinds of detail a dropped PNG chunk held. An empty chunk holds nothing; `tIME` is the date; text chunks are
 * named by their keyword ([TEXT_KEYWORDS]; any other keyword is Other), and an uncompressed XMP packet in `iTXt` is
 * searched for its fields ([xmpCategories]); every other chunk is Other.
 */
internal fun ScrubReader.droppedCategories(chunk: PngChunk): Set<ScrubCategory> =
    when {
        chunk.dataSize == 0L -> emptySet()
        chunk.type == TIME -> setOf(ScrubCategory.DateTaken)
        chunk.type == TEXT || chunk.type == COMPRESSED_TEXT -> keywordCategories(keyword(chunk))
        chunk.type == INTERNATIONAL_TEXT -> internationalCategories(chunk)
        else -> setOf(ScrubCategory.Other)
    }

/** An `iTXt` chunk: an XMP packet read for its fields, or any other text named by its keyword. */
private fun ScrubReader.internationalCategories(chunk: PngChunk): Set<ScrubCategory> {
    val keyword = keyword(chunk)
    return if (keyword == XMP_KEYWORD) xmpChunkCategories(chunk) else keywordCategories(keyword)
}

/**
 * An XMP packet in `iTXt` (keyword, NUL, compression flag, method, language and translated keyword, then the
 * packet). A compressed packet, or one larger than [ScrubLimits.maxRead], is not read: it is Other.
 */
private fun ScrubReader.xmpChunkCategories(chunk: PngChunk): Set<ScrubCategory> {
    if (chunk.dataSize > limits.maxRead) return setOf(ScrubCategory.Other)
    val data = bytes(chunk.dataStart, chunk.dataSize.toInt())
    return try {
        if (data.getOrNull(XMP_KEYWORD.length + 1) != UNCOMPRESSED) setOf(ScrubCategory.Other) else xmpCategories(data)
    } finally {
        data.fill(0)
    }
}

private fun keywordCategories(keyword: String?): Set<ScrubCategory> =
    setOf(keyword?.let { TEXT_KEYWORDS[it] } ?: ScrubCategory.Other)

/**
 * A text chunk's keyword: the Latin-1 text before its NUL, at most 79 characters. Null when no NUL ends one within
 * that. (An empty keyword names nothing in [TEXT_KEYWORDS], so it is Other as an unreadable one is.)
 */
private fun ScrubReader.keyword(chunk: PngChunk): String? {
    val head = bytes(chunk.dataStart, minOf(chunk.dataSize, KEYWORD_READ.toLong()).toInt())
    return try {
        val nul = head.indexOf(0)
        if (nul < 0) null else head.copyOf(nul).map { Char(it.toInt() and BYTE_MASK) }.joinToString("")
    } finally {
        head.fill(0)
    }
}

/**
 * Text keywords and the kind of detail each names: the PNG specification's predefined ones and those exiftool
 * writes beyond it. Title, Description, Comment, Disclaimer, Warning and any keyword not here are Other.
 */
private val TEXT_KEYWORDS: Map<String, ScrubCategory> =
    listOf("Author", "Artist", "Copyright").associateWith { ScrubCategory.OwnerSerial } +
        listOf("Creation Time", "create-date", "modify-date", "TimeStamp").associateWith { ScrubCategory.DateTaken } +
        listOf("Software").associateWith { ScrubCategory.Software } +
        listOf("Source", "Make", "Model").associateWith { ScrubCategory.CameraMakeModel }

private const val XMP_KEYWORD = "XML:com.adobe.xmp"
private const val UNCOMPRESSED: Byte = 0

/** A keyword's longest length, 79, and its NUL. */
private const val KEYWORD_READ = 80
private const val BYTE_MASK = 0xFF
private const val TIME = "tIME"
private const val TEXT = "tEXt"
private const val COMPRESSED_TEXT = "zTXt"
private const val INTERNATIONAL_TEXT = "iTXt"
