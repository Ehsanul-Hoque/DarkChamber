package dev.ehsanfahad.darkchamber.core.scrub

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImagePropertyOrientation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Every cleaned JPEG, PNG and HEIF image decodes with the platform's own decoder (ImageIO, which the viewer uses on iOS), at its
 * full size, and the decoder reads the same orientation from it as from the original — a reading of the new Exif by
 * code that is not the scrubber's.
 */
@OptIn(ExperimentalForeignApi::class)
class CleanedPictureDecodeTest {
    /** The decoded width, height and orientation (1 when none), or null when ImageIO cannot decode [bytes]. */
    private fun decode(bytes: ByteArray): Triple<Long, Long, Int>? {
        val data = bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), bytes.size.toLong()) }
        val source = CGImageSourceCreateWithData(data, null)
        try {
            val image = CGImageSourceCreateImageAtIndex(source, 0u, null) ?: return null
            val size = CGImageGetWidth(image).toLong() to CGImageGetHeight(image).toLong()
            CGImageRelease(image)
            val properties = CGImageSourceCopyPropertiesAtIndex(source, 0u, null)
            val orientation =
                memScoped {
                    val value = alloc<IntVar>()
                    val number: CFNumberRef? =
                        CFDictionaryGetValue(
                            properties,
                            kCGImagePropertyOrientation,
                        )?.reinterpret()
                    if (number != null && CFNumberGetValue(number, kCFNumberIntType, value.ptr)) value.value else 1
                }
            properties?.let { CFRelease(it) }
            return Triple(size.first, size.second, orientation)
        } finally {
            source?.let { CFRelease(it) }
            data?.let { CFRelease(it) }
        }
    }

    @Test
    fun `every cleaned JPEG decodes upright as its original does`() {
        (jpegFixtures + "photo.jpg").forEach { name ->
            val original = assertNotNull(decode(Fixtures.bytes(name)), "original $name")
            val cleaned = assertNotNull(decode(cleaned(Fixtures.bytes(name))), "cleaned $name")
            assertEquals(original, cleaned, name)
        }
    }

    @Test
    fun `the decoder reads each written orientation`() {
        mapOf(
            "orientation-3.jpg" to 3,
            "orientation-6.jpg" to 6,
            "orientation-8.jpg" to 8,
            "orientation-6-intel.jpg" to 6,
        ).forEach { (name, orientation) ->
            assertEquals(orientation, decode(cleaned(jpeg(name)))?.third, name)
        }
    }

    @Test
    fun `every cleaned PNG decodes upright as its original does`() {
        (pngFixtures + "photo.png").forEach { name ->
            val original = assertNotNull(decode(Fixtures.bytes(name)), "original $name")
            val cleaned = assertNotNull(decode(cleaned(Fixtures.bytes(name))), "cleaned $name")
            assertEquals(original, cleaned, name)
        }
    }

    @Test
    fun `every cleaned HEIF image decodes upright as its original does`() {
        // ImageIO decodes no file whose iloc carries extent indexes, the original included.
        (heicFixtures - "heic/iloc-index.heic" + "photo.heic").forEach { name ->
            val original = assertNotNull(decode(Fixtures.bytes(name)), "original $name")
            val cleaned = assertNotNull(decode(cleaned(Fixtures.bytes(name))), "cleaned $name")
            assertEquals(original, cleaned, name)
        }
    }

    @Test
    fun `the decoder reads a cleaned HEIF image's turn from irot`() {
        // ImageIO turns a HEIF image by its irot property and not by Exif (orientation-6.heic, original and cleaned,
        // reads 1); rotated.heic's irot is a quarter turn, which ImageIO reports as an orientation other than 1.
        val original = assertNotNull(decode(heic("rotated.heic"))).third
        assertTrue(original != 1, "rotated.heic reads $original")
        assertEquals(original, decode(cleaned(heic("rotated.heic")))?.third)
        assertEquals(1, decode(cleaned(heic("orientation-6.heic")))?.third)
    }

    @Test
    fun `the decoder reads each orientation written into a PNG`() {
        mapOf(
            "orientation-3.png" to 3,
            "orientation-6.png" to 6,
            "orientation-8.png" to 8,
            "orientation-6-intel.png" to 6,
            "exif-all.png" to 6,
        ).forEach { (name, orientation) ->
            assertEquals(orientation, decode(cleaned(png(name)))?.third, name)
        }
    }
}
