package dev.ehsanfahad.darkchamber.core.storage

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Whether a share's copies fit before any is written: the planned sizes plus a fixed headroom, against the free space
 * the platform reports for the area's volume. Anything the rule cannot add up or cannot read refuses.
 */
class FreeSpaceTest {
    private val mib = 1024L * 1024

    @Test
    fun the_headroom_is_64_mib() {
        assertEquals(64 * mib, SHARE_HEADROOM_BYTES)
    }

    /** Both sides of the line: exactly enough fits, one byte short does not. */
    @Test
    fun copies_fit_when_their_total_and_the_headroom_are_free() {
        val sizes = listOf(3 * mib, 5 * mib, 1L)
        val needed = sizes.sum() + SHARE_HEADROOM_BYTES

        assertTrue(fitsWithHeadroom(sizes, freeBytes = needed))
        assertTrue(fitsWithHeadroom(sizes, freeBytes = needed + 1))
        assertFalse(fitsWithHeadroom(sizes, freeBytes = needed - 1))
    }

    /** Every planned file counts, not only the first or the largest. */
    @Test
    fun every_size_counts() {
        val free = 10L + SHARE_HEADROOM_BYTES

        assertTrue(fitsWithHeadroom(listOf(4L, 6L), free))
        assertFalse(fitsWithHeadroom(listOf(4L, 7L), free))
        assertFalse(fitsWithHeadroom(listOf(11L, 0L), free))
    }

    /** Nothing to write still leaves the headroom to keep: an almost full phone is not made fuller. */
    @Test
    fun the_headroom_applies_to_an_empty_plan_too() {
        assertTrue(fitsWithHeadroom(emptyList(), SHARE_HEADROOM_BYTES))
        assertFalse(fitsWithHeadroom(emptyList(), SHARE_HEADROOM_BYTES - 1))
    }

    /** A free size the platform could not read is not taken as room. */
    @Test
    fun an_unknown_free_size_refuses() {
        assertFalse(fitsWithHeadroom(listOf(1L), freeBytes = null))
    }

    /** Sizes too large to add up refuse, rather than wrapping round to a small total that fits. */
    @Test
    fun a_total_past_the_largest_number_refuses() {
        assertFalse(fitsWithHeadroom(listOf(Long.MAX_VALUE, Long.MAX_VALUE, 2L), Long.MAX_VALUE))
        assertFalse(fitsWithHeadroom(listOf(Long.MAX_VALUE, 1L), Long.MAX_VALUE), "a later size does not start again")
        assertFalse(fitsWithHeadroom(listOf(Long.MAX_VALUE - SHARE_HEADROOM_BYTES + 1), Long.MAX_VALUE))
        assertTrue(fitsWithHeadroom(listOf(Long.MAX_VALUE - SHARE_HEADROOM_BYTES), Long.MAX_VALUE))
    }

    /** A negative size is no size a file has: it would shrink the total, so it refuses. */
    @Test
    fun a_negative_size_refuses() {
        assertFalse(fitsWithHeadroom(listOf(-5L, 10L), 100L + SHARE_HEADROOM_BYTES))
    }

    /** The platform's reading of a real folder: known, and more than nothing (the test machine has room to run). */
    @Test
    fun a_real_folders_free_space_is_known() {
        val free = freeBytesAt(SystemTemporaryDirectory)

        assertNotNull(free)
        assertTrue(free > 0, "free space reads as $free")
    }

    /** A folder that is not there has no volume to ask about: unknown, never zero or a guess. */
    @Test
    fun a_missing_folders_free_space_is_unknown() {
        assertNull(freeBytesAt(Path(SystemTemporaryDirectory, "fst-missing-${Random.nextULong()}")))
    }

    /** The area asks about its own folder's volume, and applies the rule to what it hears. */
    @Test
    fun the_area_has_room_when_its_volume_does() {
        val dir = Path(SystemTemporaryDirectory, "fst-${Random.nextULong()}")
        val asked = mutableListOf<Path>()
        var free: Long? = 10L + SHARE_HEADROOM_BYTES
        val area =
            SharedCopies(dir, SystemFileSystem, { "token" }) { path ->
                asked += path
                free
            }
        try {
            assertTrue(area.hasRoomFor(listOf(4L, 6L)))
            assertFalse(area.hasRoomFor(listOf(4L, 7L)))
            free = null
            assertFalse(area.hasRoomFor(listOf(1L)))
            assertEquals(listOf(dir, dir, dir), asked)
        } finally {
            SystemFileSystem.delete(dir, mustExist = false)
        }
    }
}
