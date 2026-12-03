package dev.ehsanfahad.darkchamber.core.scrub

/**
 * The kinds of detail in a Photoshop image-resource block — in JPEG, APP13 from [from], after its `Photoshop 3.0`
 * identifier: a list of `8BIM` resources, of which IPTC-IIM (resource 0x0404) is read field by field. The block is always removed
 * whole; this only decides what the export dialog lists.
 *
 * IPTC fields (IPTC-IIM 4.2, record 2): **Location** — Sub-location, City, Province-State, Country code and name;
 * **Date taken** — DateCreated, TimeCreated, DigitalCreationDate, DigitalCreationTime; **Software** —
 * OriginatingProgram, ProgramVersion; **Owner or serial number** — By-line, CopyrightNotice; the record version
 * and envelope record are none; every other field is **Other**. Resources other than IPTC and its digest
 * (0x0425) are Other, and so is a block that cannot be read.
 */
internal fun photoshopCategories(
    block: ByteArray,
    from: Int,
): Set<ScrubCategory> {
    val found = mutableSetOf<ScrubCategory>()
    try {
        var at = from
        while (at < block.size) {
            check(at + RESOURCE_SIGNATURE.size <= block.size)
            check(RESOURCE_SIGNATURE.indices.all { block[at + it] == RESOURCE_SIGNATURE[it] })
            val id = number(block, at + RESOURCE_SIGNATURE.size, U16_BYTES).toInt()
            // A Pascal-string name, padded so its length byte and characters fill an even count.
            val nameAt = at + RESOURCE_SIGNATURE.size + U16_BYTES
            val nameLength = number(block, nameAt, 1).toInt()
            val sizeAt = nameAt + (nameLength + 1).roundUpToEven()
            val size = number(block, sizeAt, U32_BYTES)
            val dataAt = sizeAt + U32_BYTES
            check(dataAt + size <= block.size)
            when (id) {
                IPTC_RESOURCE -> found += iptcCategories(block, dataAt, dataAt + size.toInt())
                IPTC_DIGEST -> Unit
                else -> found += ScrubCategory.Other
            }
            at = dataAt + size.toInt().roundUpToEven()
        }
    } catch (_: IllegalStateException) {
        found += ScrubCategory.Other
    }
    return found
}

/** The fields of the IPTC-IIM data from [from] to [until]: tag marker 0x1C, record, dataset, 16-bit size. */
private fun iptcCategories(
    block: ByteArray,
    from: Int,
    until: Int,
): Set<ScrubCategory> {
    val found = mutableSetOf<ScrubCategory>()
    var at = from
    while (at < until) {
        check(number(block, at, 1).toInt() == IPTC_TAG_MARKER)
        val record = number(block, at + 1, 1).toInt()
        val dataset = number(block, at + 2, 1).toInt()
        val size = number(block, at + IIM_SIZE_AT, U16_BYTES).toInt()
        // The extended-size form (top bit set) is not used for text fields; refused as unreadable.
        check(size and EXTENDED_SIZE == 0 && at + IIM_HEADER + size <= until)
        val category =
            when {
                record == ENVELOPE_RECORD -> null
                record != APPLICATION_RECORD -> ScrubCategory.Other
                dataset == RECORD_VERSION -> null
                else -> IPTC_FIELDS[dataset] ?: ScrubCategory.Other
            }
        category?.let { found += it }
        at += IIM_HEADER + size
    }
    return found
}

/** A big-endian number inside [block], refused (as unreadable) when it reaches past the end. */
private fun number(
    block: ByteArray,
    at: Int,
    width: Int,
): Long {
    check(at >= 0 && at + width <= block.size)
    return bigEndian(block, at, width)
}

private fun Int.roundUpToEven(): Int = this + (this and 1)

private val RESOURCE_SIGNATURE = "8BIM".encodeToByteArray()
private const val IPTC_RESOURCE = 0x0404
private const val IPTC_DIGEST = 0x0425
private const val IPTC_TAG_MARKER = 0x1C
private const val IIM_SIZE_AT = 3
private const val IIM_HEADER = 5
private const val EXTENDED_SIZE = 0x8000
private const val ENVELOPE_RECORD = 1
private const val APPLICATION_RECORD = 2
private const val RECORD_VERSION = 0

/** Record 2 datasets the export dialog names. */
private val IPTC_FIELDS: Map<Int, ScrubCategory> =
    listOf(90, 92, 95, 100, 101).associateWith { ScrubCategory.Location } +
        listOf(55, 60, 62, 63).associateWith { ScrubCategory.DateTaken } +
        listOf(65, 70).associateWith { ScrubCategory.Software } +
        listOf(80, 116).associateWith { ScrubCategory.OwnerSerial }
