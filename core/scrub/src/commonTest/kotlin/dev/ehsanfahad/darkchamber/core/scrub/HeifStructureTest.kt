package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Finding a HEIF image's Exif and XMP items through `iinf` and `iloc`, and refusing a file whose item locations
 * break the format. Item ranges are from the fixture script's own `iloc` reader (`t007-helper.py listing`), an
 * outside reading: in `exif-gps.heic` the Exif item is bytes 502–684 and the picture 684–745, and its `iloc` (version
 * 0, 4-byte offsets and lengths) holds the picture's entry, then the Exif item's — id at +30, data reference at
 * +32, offset at +36 and length at +40 from the box's start.
 */
class HeifStructureTest {
    private val gps: ByteArray get() = heic("exif-gps.heic")

    private val malformed: Outcome<ScrubAnswer> = Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.Malformed))

    private fun ranges(bytes: ByteArray): List<Pair<Long, Long>> = cleanablePlan(bytes).edits.map { it.start to it.end }

    @Test
    fun `every HEIF fixture can be cleaned`() {
        (heicFixtures + "photo.heic").forEach { name ->
            assertEquals(ScrubFormat.Heif, cleanablePlan(Fixtures.bytes(name)).format, name)
        }
    }

    private val unknownBlock: Outcome<ScrubAnswer> =
        Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.UnknownBlock))

    @Test
    fun `a motion photo's video after the picture cannot be cleaned`() {
        // A Samsung motion photo keeps its clip, with the clip's own details, in a top-level mpvd box; exiftool reads
        // this shape's MotionPhotoVideo back as exactly clip.mp4.
        assertEquals(unknownBlock, planOf(gps + isoBox("mpvd", Fixtures.bytes("clip.mp4"))))
    }

    @Test
    fun `a uuid box at the top level cannot be cleaned`() {
        // Where content credentials and vendors put blocks of their own, a location among them.
        val block = ByteArray(16) + "GPSLatitude=51.5".encodeToByteArray()
        assertEquals(unknownBlock, planOf(gps + isoBox("uuid", block)))
    }

    @Test
    fun `padding at the top level is left alone`() {
        for (type in listOf("free", "skip")) {
            assertEquals(ScrubFormat.Heif, cleanablePlan(gps + isoBox(type, ByteArray(8))).format, type)
        }
    }

    @Test
    fun `a HEIF image with no metadata items is left as it is`() {
        val plan = cleanablePlan(Fixtures.bytes("photo.heic"))
        assertEquals(emptyList(), plan.edits)
        assertEquals(emptySet(), plan.categories)
    }

    @Test
    fun `an Exif item's bytes are overwritten where iloc puts them`() {
        assertEquals(listOf(502L to 684L), ranges(gps))
        assertEquals(listOf(536L to 718L), ranges(heic("iloc-wide.heic")))
        assertEquals(listOf(514L to 696L), ranges(heic("iloc-index.heic")))
    }

    @Test
    fun `an item in two extents is overwritten in both`() {
        assertEquals(listOf(510L to 520L, 520L to 692L), ranges(heic("iloc-extents.heic")))
    }

    @Test
    fun `an item stored in idat is overwritten inside it`() {
        assertEquals(listOf(498L to 680L), ranges(heic("iloc-idat.heic")))
    }

    @Test
    fun `Exif and XMP items are both overwritten`() {
        assertEquals(listOf(571L to 685L, 685L to 3470L), ranges(heic("exif-xmp.heic")))
        assertEquals(listOf(522L to 3863L), ranges(heic("xmp.heic")))
    }

    @Test
    fun `items with 32-bit ids are found`() {
        // items-wide: iinf version 1, infe version 3, iloc version 2; Exif 593–707, XMP 707–3492.
        val bytes = heic("items-wide.heic")
        assertEquals(listOf(593L to 707L, 707L to 3492L), ranges(bytes))
        assertEquals(
            setOf(ScrubCategory.Location, ScrubCategory.CameraMakeModel, ScrubCategory.Other),
            cleanablePlan(bytes).categories,
        )
    }

    @Test
    fun `an item entry too old to carry a type is left alone`() {
        // infe versions 0 and 1 have no item type: xmp.heic's mime entry set to version 1.
        val bytes = heic("xmp.heic")
        bytes[bytes.indexOfText("mime") - 8] = 1
        assertEquals(emptyList(), ranges(bytes))
    }

    @Test
    fun `each item location and each extent count against the parts limit`() {
        // exif-gps: 3 top-level boxes, 7 in meta, 2 infe entries, 2 iloc entries, one extent in each entry.
        assertEquals(
            Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded)),
            planOf(gps, ScrubLimits(maxParts = 15)),
        )
        assertIs<ScrubAnswer.Cleanable>(
            assertIs<Outcome.Ok<ScrubAnswer>>(planOf(gps, ScrubLimits(maxParts = 16))).value,
        )
    }

    @Test
    fun `an iloc whose extents take no bytes cannot keep the plan going`() {
        // Offset and length fields of size 0 make an extent take no room in iloc, so 65,535 of them per entry cost
        // nothing to write: 100 such entries are 6.5 million extents for a plan to walk.
        val entries = 100
        val body =
            byteArrayOf(0, 0, 0, 0, 0, 0, (entries ushr 8).toByte(), entries.toByte()) +
                (0 until entries)
                    .map { byteArrayOf(0x10, it.toByte(), 0, 0, 0xFF.toByte(), 0xFF.toByte()) }
                    .reduce(ByteArray::plus)
        assertEquals(
            Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded)),
            planOf(gps.withIloc(isoBox("iloc", body))),
        )
    }

    /** This file with its `iloc` box replaced by [iloc], and `meta`'s size changed to match. */
    private fun ByteArray.withIloc(iloc: ByteArray): ByteArray {
        val meta = boxAt("meta")
        val at = boxAt("iloc")
        val old = u32(this, at).toInt()
        val out = copyOfRange(0, at) + iloc + copyOfRange(at + old, size)
        val metaSize = u32(this, meta).toInt() + iloc.size - old
        for (i in 0 until 4) out[meta + i] = (metaSize ushr (24 - 8 * i)).toByte()
        return out
    }

    @Test
    fun `an item offset before what holds it cannot be cleaned`() {
        // iloc-idat-wide: 8-byte offsets; the Exif item's at +48. -4 would reach into idat's own header.
        val bytes = heic("iloc-idat-wide.heic")
        val at = bytes.boxAt("iloc") + 48
        for (i in 0 until 7) bytes[at + i] = 0xFF.toByte()
        bytes[at + 7] = 0xFC.toByte()
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `an index field of an unknown size cannot be cleaned`() {
        assertEquals(malformed, planOf(heic("iloc-index.heic").also { it[it.boxAt("iloc") + 13] = 0x03 }))
    }

    @Test
    fun `a mime entry's strings larger than a plan reads cannot be cleaned`() {
        // xmp-named: the XMP entry's name is 200 characters, so its strings are 221 bytes; its iloc 36. The XMP item
        // is cut to 100 bytes (length at +40) so only the strings pass the limit.
        val bytes = heic("xmp-named.heic")
        val iloc = bytes.boxAt("iloc")
        bytes[iloc + 41] = 0
        bytes[iloc + 42] = 0
        bytes[iloc + 43] = 100
        assertEquals(
            Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded)),
            planOf(bytes, ScrubLimits(maxRead = 220)),
        )
        assertIs<ScrubAnswer.Cleanable>(
            assertIs<Outcome.Ok<ScrubAnswer>>(planOf(bytes, ScrubLimits(maxRead = 221))).value,
        )
    }

    @Test
    fun `an item entry that ends before its own type cannot be cleaned`() {
        // exif-gps's Exif entry (166, 21 bytes) cut to its version and flags, the rest made a box named mime: the
        // entry's item type is then read from that box's name, and its strings would start past the entry's end.
        val bytes = gps
        byteArrayOf(0, 0, 0, 12).copyInto(bytes, 166)
        byteArrayOf(0, 0, 0, 9).copyInto(bytes, 178)
        "mime".encodeToByteArray().copyInto(bytes, 182)
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `a mime item of another content type is left alone`() {
        val bytes = heic("xmp.heic")
        val type = bytes.indexOfText("application/rdf+xml")
        bytes[type + 18] = 'X'.code.toByte() // application/rdf+xmX
        assertEquals(emptyList(), ranges(bytes))
    }

    @Test
    fun `a box in iinf that is not an item entry is left alone`() {
        // xmp.heic's mime entry renamed infX: its bytes would still read as a mime item if read as an entry.
        val bytes = heic("xmp.heic")
        bytes[bytes.indexOfText("mime") - 9] = 'X'.code.toByte()
        assertEquals(emptyList(), ranges(bytes))
    }

    @Test
    fun `nothing changes size`() {
        (heicFixtures + "photo.heic").forEach { name ->
            val bytes = Fixtures.bytes(name)
            assertEquals(bytes.size, cleaned(bytes).size, name)
            cleanablePlan(bytes).edits.forEach { assertEquals(it.end - it.start, it.replacement.size.toLong(), name) }
        }
    }

    @Test
    fun `planning reads no picture data`() {
        val source = ArraySource(gps)
        assertIs<Outcome.Ok<ScrubAnswer>>(Scrubber.plan(source))
        source.reads.forEach { (position, size) ->
            assertTrue(position + size <= 684 || position >= 745, "read of $size bytes at $position")
        }
    }

    @Test
    fun `an item iloc does not locate cannot be cleaned`() {
        val bytes = gps.also { it[it.boxAt("iloc") + 31] = 9 } // the Exif entry now locates item 9
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `an item stored in another file cannot be cleaned`() {
        val bytes = gps.also { it[it.boxAt("iloc") + 33] = 1 } // data reference 1, not this file
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `an item located past the end of the file cannot be cleaned`() {
        val past = gps.also { it[it.boxAt("iloc") + 37] = 0x7F } // offset 0x7F01F6
        assertEquals(malformed, planOf(past))
        // Length 0 means "to the end" in iloc: the Exif item would run over the picture.
        val toTheEnd = gps.also { it[it.boxAt("iloc") + 43] = 0 }
        assertEquals(malformed, planOf(toTheEnd))
        // Ending exactly at the end of the file is fine (182 + 61 bytes: the Exif item and the picture).
        val upToTheEnd = gps.also { it[it.boxAt("iloc") + 43] = (182 + 61).toByte() }
        assertEquals(listOf(502L to 745L), ranges(upToTheEnd))
        val oneMore = gps.also { it[it.boxAt("iloc") + 43] = (182 + 62).toByte() }
        assertEquals(malformed, planOf(oneMore))
    }

    @Test
    fun `an iloc of an unknown version or field size cannot be cleaned`() {
        assertEquals(malformed, planOf(gps.also { it[it.boxAt("iloc") + 8] = 3 }))
        // Version 3 over a version 1 layout: read as version 1 it would be a well-formed iloc.
        assertEquals(malformed, planOf(heic("iloc-idat.heic").also { it[it.boxAt("iloc") + 8] = 3 }))
        assertEquals(malformed, planOf(gps.also { it[it.boxAt("iloc") + 12] = 0x34 })) // 3-byte offsets
        assertEquals(malformed, planOf(gps.also { it[it.boxAt("iloc") + 12] = 0x45 })) // 5-byte lengths
        assertEquals(malformed, planOf(gps.also { it[it.boxAt("iloc") + 13] = 0x30 })) // 3-byte base offsets
        // Laid out consistently in sizes the format does not allow: only the size check refuses them.
        assertEquals(malformed, planOf(Fixtures.bytes("heic/refused/iloc-two-byte.heic")))
        assertEquals(malformed, planOf(Fixtures.bytes("heic/refused/iloc-two-byte-index.heic")))
    }

    @Test
    fun `reserved bits in iloc are ignored`() {
        // Version 0 has no index size: the low nibble of its sizes is reserved.
        assertEquals(listOf(502L to 684L), ranges(gps.also { it[it.boxAt("iloc") + 13] = 0x04 }))
        // Version 1's construction method is the low 4 bits of a 16-bit field (iloc-idat's Exif entry, at +34).
        val idat = heic("iloc-idat.heic").also { it[it.boxAt("iloc") + 34] = 0x10 }
        assertEquals(listOf(498L to 680L), ranges(idat))
    }

    @Test
    fun `an iloc that claims more entries than it holds cannot be cleaned`() {
        assertEquals(malformed, planOf(gps.also { it[it.boxAt("iloc") + 15] = 3 }))
    }

    @Test
    fun `an item built from another item cannot be cleaned`() {
        // iloc-idat: version 1; the Exif entry's construction method is the low byte at +35.
        assertEquals(malformed, planOf(heic("iloc-idat.heic").also { it[it.boxAt("iloc") + 35] = 2 }))
    }

    @Test
    fun `an item past the end of idat cannot be cleaned`() {
        // iloc-idat: the Exif item is idat's whole body (182 bytes, length at +44).
        val bytes = heic("iloc-idat.heic")
        assertEquals(malformed, planOf(bytes.copyOf().also { it[it.boxAt("iloc") + 47] = (182 + 1).toByte() }))
        assertEquals(malformed, planOf(bytes.copyOf().also { it[it.boxAt("iloc") + 43] = 1 })) // offset 1
    }

    @Test
    fun `an item in idat with no idat cannot be cleaned`() {
        val bytes = heic("iloc-idat.heic")
        val at = bytes.boxAt("idat")
        "free".encodeToByteArray().copyInto(bytes, at + 4)
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `two items over the same bytes cannot be cleaned`() {
        // exif-xmp: the XMP entry's offset (at +50) moved onto the Exif item's 571.
        val bytes = heic("exif-xmp.heic")
        val iloc = bytes.boxAt("iloc")
        bytes[iloc + 52] = 0x02
        bytes[iloc + 53] = 0x3B.toByte()
        assertEquals(malformed, planOf(bytes))
    }

    @Test
    fun `an iloc larger than a plan reads cannot be cleaned`() {
        // exif-gps's iloc box is 44 bytes, its body 36; the Exif item cut to 30 bytes, so only the iloc passes the
        // limit.
        val bytes = gps.also { it[it.boxAt("iloc") + 43] = 30 }
        assertEquals(
            Outcome.Ok(ScrubAnswer.CouldNotClean(CouldNotCleanReason.LimitExceeded)),
            planOf(bytes, ScrubLimits(maxRead = 35)),
        )
        assertIs<ScrubAnswer.Cleanable>(
            assertIs<Outcome.Ok<ScrubAnswer>>(planOf(bytes, ScrubLimits(maxRead = 36))).value,
        )
    }
}
