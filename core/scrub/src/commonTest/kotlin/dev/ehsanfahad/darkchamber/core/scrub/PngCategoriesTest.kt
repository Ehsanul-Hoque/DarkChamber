package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.CameraMakeModel
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.DateTaken
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.ExtraImages
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Location
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Other
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.OwnerSerial
import dev.ehsanfahad.darkchamber.core.scrub.ScrubCategory.Software
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * The kinds of detail a PNG's plan reports finding. Each `png/text-` fixture is `photo.png` with one text chunk
 * written by exiftool (the keyword in its name), so each keyword's mapping is pinned on its own.
 */
class PngCategoriesTest {
    private val photo: ByteArray get() = Fixtures.bytes("photo.png")

    private fun categoriesOf(bytes: ByteArray): Set<ScrubCategory> = cleanablePlan(bytes).categories

    private fun text(
        type: String,
        data: ByteArray,
    ): ByteArray = inserted(photo, 54, pngChunk(type, data))

    @Test
    fun `each text keyword is reported as its kind of detail`() {
        mapOf(
            "Author" to OwnerSerial,
            "Artist" to OwnerSerial,
            "Copyright" to OwnerSerial,
            "CreationTime" to DateTaken,
            "CreateDate" to DateTaken,
            "ModDate" to DateTaken,
            "TimeStamp" to DateTaken,
            "Software" to Software,
            "Source" to CameraMakeModel,
            "Make" to CameraMakeModel,
            "Model" to CameraMakeModel,
            "Title" to Other,
            "Description" to Other,
            "Disclaimer" to Other,
            "Warning" to Other,
            "Comment" to Other,
            "unknown" to Other,
        ).forEach { (keyword, category) ->
            assertEquals(setOf(category), categoriesOf(png("text-$keyword.png")), keyword)
        }
    }

    @Test
    fun `compressed and international text is reported by its keyword`() {
        listOf("ztxt-Author", "itxt-Author", "itxt-z-Author").forEach { name ->
            assertEquals(setOf(OwnerSerial), categoriesOf(png("$name.png")), name)
        }
    }

    @Test
    fun `a keyword is read only up to its NUL`() {
        assertEquals(setOf(Other), categoriesOf(text("tEXt", "AuthorJane".encodeToByteArray())))
        // A known keyword with no NUL after it is no keyword: the chunk is damaged.
        assertEquals(setOf(Other), categoriesOf(text("tEXt", "Author".encodeToByteArray())))
        assertEquals(setOf(OwnerSerial), categoriesOf(text("tEXt", "Author".encodeToByteArray() + 0)))
    }

    @Test
    fun `a time chunk is the date`() {
        assertEquals(setOf(DateTaken), categoriesOf(png("time.png")))
    }

    @Test
    fun `an XMP packet is searched for its fields`() {
        assertEquals(
            setOf(Location, CameraMakeModel, DateTaken, Software, OwnerSerial, Other),
            categoriesOf(png("xmp.png")),
        )
    }

    @Test
    fun `a compressed XMP packet is only other details`() {
        // xmp.png: iTXt at 54, keyword "XML:com.adobe.xmp" (17 bytes) and its NUL, then the compression flag.
        val bytes = png("xmp.png").also { it[62 + 18] = 1 }
        assertEquals(setOf(Other), categoriesOf(bytes))
    }

    @Test
    fun `an XMP packet larger than a plan reads is only other details`() {
        val answer = planOf(png("xmp.png"), ScrubLimits(maxRead = 938))
        val plan = assertIs<ScrubAnswer.Cleanable>(assertIs<Outcome.Ok<ScrubAnswer>>(answer).value).plan
        assertEquals(setOf(Other), plan.categories)
        val whole = planOf(png("xmp.png"), ScrubLimits(maxRead = 939))
        val wholePlan = assertIs<ScrubAnswer.Cleanable>(assertIs<Outcome.Ok<ScrubAnswer>>(whole).value).plan
        assertEquals(6, wholePlan.categories.size)
    }

    @Test
    fun `an unknown chunk is other details`() {
        assertEquals(setOf(Other), categoriesOf(png("private.png")))
    }

    @Test
    fun `an empty chunk reports nothing`() {
        assertEquals(emptySet(), categoriesOf(inserted(photo, 54, pngChunk("tEXt"))))
    }

    @Test
    fun `a picture after IEND is an extra image and zero padding is nothing`() {
        assertEquals(setOf(ExtraImages), categoriesOf(png("trailer.png")))
        assertEquals(emptySet(), categoriesOf(photo + ByteArray(40)))
        assertEquals(setOf(Other), categoriesOf(photo + "vendor".encodeToByteArray()))
    }
}
