package dev.ehsanfahad.darkchamber.core.storage

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.files.SystemTemporaryDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The reading is the volume's own: "available for important usage" counts what the system can free on demand, so it is
 * never less than the file system's plain free size (give or take what other processes write meanwhile).
 */
class FreeSpaceIosTest {
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun the_reading_is_at_least_the_file_systems_free_size() {
        val dir = SystemTemporaryDirectory
        val attributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(dir.toString(), null)
        val plain = assertNotNull((attributes?.get(NSFileSystemFreeSize) as? NSNumber)?.longLongValue)

        val free = assertNotNull(freeBytesAt(dir))

        assertTrue(free >= plain - 64L * 1024 * 1024, "read $free, the file system says $plain free")
    }
}
