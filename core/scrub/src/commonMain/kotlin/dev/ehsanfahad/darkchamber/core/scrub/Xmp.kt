package dev.ehsanfahad.darkchamber.core.scrub

/**
 * The kinds of detail named in an XMP packet. XMP is open-ended — any namespace, any property — so it is searched
 * for known property names rather than parsed, and always counts as **Other** besides: a packet holds more than
 * any list of names.
 *
 * A property is found by its local name after a namespace prefix (any prefix: `exif:GPSLatitude`, `foo:GPSLatitude`),
 * written as an element or an attribute. **Location** — GPSLatitude, GPSLongitude, City, State, Country, Location;
 * **Camera make and model** — Make, Model, Lens, LensModel; **Date taken** — DateTimeOriginal, CreateDate,
 * DateCreated; **Software** — CreatorTool; **Owner or serial number** — SerialNumber, BodySerialNumber,
 * CameraOwnerName, creator, rights.
 */
internal fun xmpCategories(packet: ByteArray): Set<ScrubCategory> {
    val text = packet.decodeToString()
    return XMP_PROPERTIES.filterKeys { text.namesProperty(it) }.values.toSet() + ScrubCategory.Other
}

/** Whether `:`[name] appears as a whole local name: followed by what ends an XML name in a tag. */
private fun String.namesProperty(name: String): Boolean {
    var from = 0
    while (true) {
        val at = indexOf(":$name", from)
        if (at < 0) return false
        val after = getOrNull(at + name.length + 1)
        if (after == null || after in NAME_ENDS) return true
        from = at + 1
    }
}

private val NAME_ENDS = setOf('=', '>', '/', ' ', '\t', '\r', '\n')

private val XMP_PROPERTIES: Map<String, ScrubCategory> =
    listOf(
        "GPSLatitude",
        "GPSLongitude",
        "City",
        "State",
        "Country",
        "Location",
    ).associateWith { ScrubCategory.Location } +
        listOf("Make", "Model", "Lens", "LensModel").associateWith { ScrubCategory.CameraMakeModel } +
        listOf("DateTimeOriginal", "CreateDate", "DateCreated").associateWith { ScrubCategory.DateTaken } +
        listOf("CreatorTool").associateWith { ScrubCategory.Software } +
        listOf("SerialNumber", "BodySerialNumber", "CameraOwnerName", "creator", "rights")
            .associateWith { ScrubCategory.OwnerSerial }
