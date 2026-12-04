package dev.ehsanfahad.darkchamber.core.scrub

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.duration
import platform.AVFoundation.preferredTransform
import platform.AVFoundation.tracks
import platform.AVFoundation.tracksWithMediaType
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Every cleaned movie is read by the platform's own media framework (AVFoundation, which the viewer plays through on
 * iOS) as its original is: the same duration, the same tracks, and the same turn of its picture — a reading of the
 * cleaned structure by code that is not the scrubber's.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class CleanedMovieReadTest {
    /** What AVFoundation reads: the duration in seconds, the track count, and the video's transform (a, b, c, d). */
    private data class Reading(
        val seconds: Double,
        val tracks: Int,
        val turn: List<Double>?,
    )

    // The asset's synchronous properties are deprecated in favour of loading them asynchronously; a test reading a
    // local file can wait for them, and the synchronous ones keep it plain.
    @Suppress("DEPRECATION")
    private fun read(
        bytes: ByteArray,
        name: String,
    ): Reading {
        // AVFoundation needs the file's extension to know its format.
        val path = NSTemporaryDirectory() + "scrub-test-" + name.replace('/', '-')
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        assertTrue(data.writeToFile(path, atomically = true), "write $path")
        try {
            val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null)
            val video = asset.tracksWithMediaType(AVMediaTypeVideo).firstOrNull() as AVAssetTrack?
            val turn = video?.preferredTransform?.useContents { listOf(a, b, c, d) }
            return Reading(CMTimeGetSeconds(asset.duration), asset.tracks.size, turn)
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(path, null)
        }
    }

    @Test
    fun `every cleaned movie is read as its original is`() {
        movieFixtures.forEach { name ->
            val original = read(Fixtures.bytes(name), name)
            assertTrue(original.tracks > 0 && original.seconds > 0.0, "original $name: $original")
            assertEquals(original, read(cleaned(Fixtures.bytes(name)), name), name)
        }
    }

    @Test
    fun `a cleaned movie keeps its turn`() {
        val turn = read(cleaned(movie("rotated.mp4")), "rotated.mp4").turn
        assertNotEquals(listOf(1.0, 0.0, 0.0, 1.0), turn)
        assertEquals(read(movie("rotated.mp4"), "rotated.mp4").turn, turn)
    }
}
