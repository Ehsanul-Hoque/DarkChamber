package dev.ehsanfahad.darkchamber.core.scrub

import java.io.File
import kotlin.test.Test

/**
 * Writes every fixture's cleaned file to the folder named by the `SCRUB_OUTPUT_DIR` environment variable, so tools
 * outside this code (exiftool, the platform's decoders) can check what the scrubber writes. Does nothing when the
 * variable is unset, which is every ordinary run.
 */
class WriteCleanedFixtures {
    @Test
    fun `write cleaned fixtures for outside checks`() {
        val dir = System.getenv("SCRUB_OUTPUT_DIR")?.let(::File) ?: return
        val pictures = jpegFixtures + "photo.jpg" + pngFixtures + "photo.png" + heicFixtures + "photo.heic"
        (pictures + movieFixtures).forEach { name ->
            File(dir, name).apply { parentFile?.mkdirs() }.writeBytes(cleaned(Fixtures.bytes(name)))
        }
    }
}
