package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.CameraMakeModel
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.DateTaken
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Location
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Other
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.OwnerSerial
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Software
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The kinds of detail a movie's plan reports, from the tags it parses. Every `tags/` fixture is `clip.mp4` with one
 * tag written by exiftool, and `clip.mp4` already carries ffmpeg's encoder tag (an encoder item in its item list):
 * so each expects Software beside its own category. Positions are from an outside reading (`movie-boxes.py`).
 */
class MovieCategoriesTest {
    private fun categories(
        bytes: ByteArray,
        limits: ScrubLimits = ScrubLimits(),
    ): Set<ScrubCategory> {
        val ok = assertIs<Outcome.Ok<ScrubAnswer>>(planOf(bytes, limits))
        return assertIs<ScrubAnswer.Cleanable>(ok.value, "expected cleanable, was ${ok.value}").plan.categories
    }

    private fun tagged(vararg expected: Pair<String, ScrubCategory>) {
        expected.forEach { (name, category) ->
            assertEquals(setOf(category, Software), categories(movie("tags/$name.mp4")), name)
        }
    }

    @Test
    fun `the encoder's tag is Software`() {
        assertEquals(setOf(Software), categories(Fixtures.bytes("clip.mp4")))
    }

    @Test
    fun `a movie with no tags and no times reports nothing`() {
        assertEquals(emptySet(), categories(Fixtures.bytes("clip.3gp")))
    }

    @Test
    fun `each QuickTime key is reported by its category`() {
        tagged(
            "keys-GPSCoordinates" to Location,
            "keys-LocationName" to Location,
            "keys-Make" to CameraMakeModel,
            "keys-Model" to CameraMakeModel,
            "keys-AndroidMake" to CameraMakeModel,
            "keys-AndroidModel" to CameraMakeModel,
            "keys-Software" to Software,
            "keys-AndroidVersion" to Software,
            "keys-CreationDate" to DateTaken,
            "keys-Author" to OwnerSerial,
            "keys-Artist" to OwnerSerial,
            "keys-Copyright" to OwnerSerial,
            "keys-Title" to Other,
        )
    }

    @Test
    fun `each user data atom is reported by its category`() {
        tagged(
            "userdata-GPSCoordinates" to Location,
            "userdata-LocationInformation" to Location,
            "userdata-Make" to CameraMakeModel,
            "userdata-Model" to CameraMakeModel,
            "userdata-ContentCreateDate" to DateTaken,
            "userdata-DateTimeOriginal" to DateTaken,
            "userdata-SoftwareVersion" to Software,
            "userdata-Author" to OwnerSerial,
            "userdata-Copyright" to OwnerSerial,
            "userdata-SerialNumber" to OwnerSerial,
            "userdata-Album" to Other,
        )
    }

    @Test
    fun `each item list atom is reported by its category`() {
        tagged(
            "itemlist-Artist" to OwnerSerial,
            "itemlist-ContentCreateDate" to DateTaken,
            "itemlist-Title" to Other,
        )
    }

    @Test
    fun `keys are reported once and not again through their item list`() {
        // keys.mp4's item list names its entries by index (1–5); read as atoms, they would be Other.
        assertEquals(setOf(Location, CameraMakeModel, Software, DateTaken), categories(movie("keys.mp4")))
    }

    @Test
    fun `header times that are set are the date taken`() {
        assertEquals(setOf(DateTaken, Software), categories(movie("times.mp4")))
        assertEquals(setOf(DateTaken, Software), categories(movie("times-v1.mp4")))
    }

    @Test
    fun `XMP is read for its fields in either place`() {
        assertEquals(setOf(Location, CameraMakeModel, Other, Software), categories(movie("xmp.mp4")))
        // QuickTime keeps it in an XMP_ atom, beside ffmpeg's software atom.
        assertEquals(setOf(Location, CameraMakeModel, Other, Software), categories(movie("xmp.mov")))
        assertEquals(setOf(CameraMakeModel, Other, Software), categories(movie("uuid-xmp-moov.mp4")))
    }

    @Test
    fun `XMP larger than the read limit is Other`() {
        // xmp.mp4's XMP box is 857–3864, its packet the 2,983 bytes after the 24-byte header.
        val xmp = movie("xmp.mp4")
        assertEquals(setOf(Location, CameraMakeModel, Other, Software), categories(xmp, ScrubLimits(maxRead = 2983)))
        assertEquals(setOf(Other, Software), categories(xmp, ScrubLimits(maxRead = 2982)))
    }

    @Test
    fun `a key list larger than the read limit is Other`() {
        // keys.mp4's key list is 897–1098: a 193-byte body.
        val keys = movie("keys.mp4")
        assertEquals(
            setOf(Location, CameraMakeModel, Software, DateTaken),
            categories(keys, ScrubLimits(maxRead = 193)),
        )
        assertEquals(setOf(Other, Software), categories(keys, ScrubLimits(maxRead = 192)))
    }

    @Test
    fun `a track's own tags are reported`() {
        // tracks.mov: the movie's software atom, and the sound track's name.
        assertEquals(setOf(Software, Other), categories(movie("tracks.mov")))
    }

    @Test
    fun `the zero word ending a QuickTime user data list is no detail`() {
        assertEquals(setOf(Software), categories(movie("udta-terminator.mov")))
    }

    @Test
    fun `a damaged tag is Other and its box is still freed`() {
        // clip.mp4's encoder atom (2197–2233) made one byte longer than its item list.
        val clip = Fixtures.bytes("clip.mp4")
        val damaged = clip.copyOf().also { it[2200] = (it[2200] + 1).toByte() }
        assertEquals(setOf(Other), categories(damaged))
        assertEquals("free", cleaned(damaged).decodeToString(2140, 2144))
    }

    @Test
    fun `the tags a plan reads are zeroed once planned`() {
        // Box headers, extended types and header times are 16 bytes or fewer; anything longer is a tag's content.
        listOf("keys.mp4", "xmp.mp4", "xmp.mov").forEach { name ->
            val source = ArraySource(movie(name))
            Scrubber.plan(source, ScrubLimits())
            val held = source.buffersFilled.filter { it.size > 16 }
            assertTrue(held.isNotEmpty(), name)
            held.forEach { array -> assertTrue(array.all { it == 0.toByte() }, "$name: ${array.size} bytes left") }
        }
    }

    @Test
    fun `padding inside user data or metadata is no detail`() {
        assertEquals(
            setOf(Software),
            categories(appended(isoBox("udta", isoBox("free", ByteArray(4)) + isoBox("skip")))),
        )
        assertEquals(setOf(Software), categories(appended(metaBox(handler("mdir") + isoBox("free") + isoBox("skip")))))
    }

    @Test
    fun `an unknown box inside metadata is Other`() {
        assertEquals(setOf(Software, Other), categories(appended(metaBox(handler("mdir") + isoBox("abcd")))))
    }

    @Test
    fun `only a zero word may end a user data list`() {
        val loci = isoBox("loci", ByteArray(4))
        assertEquals(setOf(Software, Location), categories(appended(isoBox("udta", loci + ByteArray(4)))))
        assertEquals(setOf(Software, Other), categories(appended(isoBox("udta", loci + byteArrayOf(0, 0, 0, 1)))))
    }

    @Test
    fun `a damaged key list is Other`() {
        val make = key("com.apple.quicktime.make")
        val named = make.copyOfRange(4, make.size)
        assertEquals(setOf(Software, CameraMakeModel), categories(inMovie(keyed(1, make))))
        // One key more than the list holds; a key shorter than its own header; a key running past the list.
        assertEquals(setOf(Software, Other), categories(inMovie(keyed(2, make))))
        assertEquals(setOf(Software, Other), categories(inMovie(keyed(1, byteArrayOf(0, 0, 0, 7) + named))))
        assertEquals(setOf(Software, Other), categories(inMovie(keyed(1, byteArrayOf(0, 0, 1, 0) + named))))
    }

    @Test
    fun `a key list too short for its own count is Other`() {
        // No room for the version, flags and count; then the version and flags only.
        val empty = isoBox("meta", handler("mdta") + isoBox("keys"))
        assertEquals(setOf(Software, Other), categories(inMovie(empty)))
        val noCount = isoBox("meta", handler("mdta") + isoBox("keys", ByteArray(4)))
        assertEquals(setOf(Software, Other), categories(inMovie(noCount)))
    }

    /** `clip.mp4` with [box] after its last byte, at the top level — nothing moves. */
    private fun appended(box: ByteArray): ByteArray = Fixtures.bytes("clip.mp4") + box

    /**
     * `clip.mp4` with [box] added at the end of its `moov` (1416–2233, the file's last box), whose size grows to
     * match — nothing else moves. (A QuickTime-form `meta` cannot sit at the top level: recognition reads a top-level
     * `meta` as MP4's form.)
     */
    private fun inMovie(box: ByteArray): ByteArray {
        val bytes = appended(box)
        val size = 2233 - 1416 + box.size
        byteArrayOf((size shr 24).toByte(), (size shr 16).toByte(), (size shr 8).toByte(), size.toByte())
            .copyInto(bytes, 1416)
        return bytes
    }

    /** A `meta` in MP4's full-box form holding [children]. */
    private fun metaBox(children: ByteArray): ByteArray = isoBox("meta", ByteArray(4) + children)

    /** A handler box of [type]. */
    private fun handler(type: String): ByteArray =
        isoBox(
            "hdlr",
            ByteArray(8) + type.encodeToByteArray() + ByteArray(13),
        )

    /** One key: its 32-bit size, the `mdta` namespace, and [name]. */
    private fun key(name: String): ByteArray {
        val size = 8 + name.length
        return byteArrayOf(0, 0, (size shr 8).toByte(), size.toByte()) + "mdta".encodeToByteArray() +
            name.encodeToByteArray()
    }

    /** A QuickTime-form `meta` (handler `mdta`) whose key list says it holds [count] keys and holds [keys]. */
    private fun keyed(
        count: Int,
        keys: ByteArray,
    ): ByteArray =
        isoBox(
            "meta",
            handler("mdta") + isoBox("keys", byteArrayOf(0, 0, 0, 0, 0, 0, 0, count.toByte()) + keys),
        )

    @Test
    fun `everything in one QuickTime file is reported`() {
        assertEquals(setOf(Location, CameraMakeModel, Other, Software), categories(movie("all.mov")))
    }

    @Test
    fun `an M4A's tags are reported`() {
        assertEquals(setOf(Other, OwnerSerial, DateTaken, Software), categories(movie("audio-tags.m4a")))
    }
}
