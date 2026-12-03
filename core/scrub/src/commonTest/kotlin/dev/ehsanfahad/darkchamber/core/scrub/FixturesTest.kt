package dev.ehsanfahad.darkchamber.core.scrub

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/** The generated fixture source carries the tool-made files whole, on every platform the tests run on. */
class FixturesTest {
    @Test
    fun `a fixture arrives with its exact length and first bytes`() {
        val png = Fixtures.bytes("photo.png")
        assertEquals(180, png.size)
        assertEquals(listOf(0x89, 0x50, 0x4E, 0x47), png.take(4).map { it.toInt() and 0xFF })
    }

    @Test
    fun `every call hands out its own array`() {
        assertNotSame(Fixtures.bytes("photo.jpg"), Fixtures.bytes("photo.jpg"))
    }

    @Test
    fun `the readme is not a fixture`() {
        assertTrue("README.md" !in Fixtures.names)
        assertTrue("clip.mp4" in Fixtures.names)
    }

    @Test
    fun `a fixture in a folder is named by its path`() {
        assertTrue("jpeg/tags/exif-Make.jpg" in Fixtures.names)
        assertTrue("exif-Make.jpg" !in Fixtures.names)
    }
}
