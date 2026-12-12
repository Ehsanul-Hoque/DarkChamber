package dev.ehsanfahad.darkchamber.core.storage

import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The reading is the volume's own, checked against the JVM's other way of asking (another code path, one volume). */
class FreeSpaceAndroidTest {
    @Test
    fun the_reading_matches_the_file_stores() {
        val dir: Path = SystemTemporaryDirectory
        val store = Files.getFileStore(Paths.get(dir.toString())).usableSpace

        val free = assertNotNull(freeBytesAt(dir))

        // Other processes write meanwhile: the two readings agree to within a few MiB, not to the byte.
        assertTrue(abs(free - store) < 64L * 1024 * 1024, "read $free, the file store says $store")
    }
}
