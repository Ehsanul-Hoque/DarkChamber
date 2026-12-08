package dev.ehsanfahad.darkchamber.core.scrub

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/**
 * What a cleaned PNG keeps and drops. Every fixture is `photo.png` with chunks added by a tool (exiftool, ffmpeg) or
 * the fixture script, so a file cleaned of what was added is `photo.png` again, byte for byte — and a file holding
 * only chunks the cleaned file keeps comes back unchanged.
 */
class PngKeepDropTest {
    private val photo: ByteArray get() = Fixtures.bytes("photo.png")

    @Test
    fun `colour and light and animation chunks are kept`() {
        // keep-all: gAMA, sBIT, bKGD, tRNS, mDCV, cLLI; hdr: cICP, cHRM; icc: iCCP; palette: PLTE;
        // animated: acTL, fcTL, fdAT; photo: pHYs.
        listOf("keep-all", "hdr", "icc", "palette", "animated").forEach { name ->
            val bytes = png("$name.png")
            assertContentEquals(bytes, cleaned(bytes), name)
        }
    }

    @Test
    fun `text and time and unknown chunks are dropped whole`() {
        val added =
            pngFixtures.filter { it.startsWith("png/text-") } +
                listOf("ztxt-Author", "itxt-Author", "itxt-z-Author", "time", "xmp", "private").map { "png/$it.png" }
        added.forEach { name -> assertContentEquals(photo, cleaned(Fixtures.bytes(name)), name) }
    }

    @Test
    fun `chunks dropped on both sides of the picture data all go`() {
        val bytes =
            inserted(
                inserted(photo, 168, pngChunk("tIME", ByteArray(7))),
                54,
                pngChunk("tEXt", "Author".encodeToByteArray() + 0 + "Jane".encodeToByteArray()),
            )
        assertContentEquals(photo, cleaned(bytes))
    }

    @Test
    fun `an empty chunk is dropped`() {
        assertContentEquals(photo, cleaned(inserted(photo, 54, pngChunk("tEXt"))))
    }

    @Test
    fun `data after IEND is dropped`() {
        assertContentEquals(photo, cleaned(png("trailer.png")))
        assertContentEquals(photo, cleaned(photo + ByteArray(40)))
    }

    @Test
    fun `the macOS PNG keeps its sRGB chunk`() {
        // sips.png: IHDR, sRGB 33–46, eXIf 46–126, iTXt 126–595, IDAT, IEND.
        val bytes = png("sips.png")
        val kept = cleaned(bytes)
        assertContentEquals(bytes.copyOfRange(33, 46), kept.copyOfRange(33, 46))
    }

    @Test
    fun `cleaning a cleaned PNG changes nothing`() {
        pngFixtures.forEach { name ->
            val once = cleaned(Fixtures.bytes(name))
            assertContentEquals(once, cleaned(once), name)
        }
    }

    @Test
    fun `a dropped chunk is described as one range cut out`() {
        val plan = cleanablePlan(png("time.png")) // tIME from 54 to 73
        assertEquals(listOf(Triple(54L, 73L, emptyList<Byte>())), plan.described().first)
    }
}
