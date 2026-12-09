package dev.ehsanfahad.darkchamber.core.storage

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.files.Path
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLVolumeAvailableCapacityForImportantUsageKey

// "Available for important usage": the capacity Apple says to check before something the user asked for — it counts
// space the system can free on demand (purgeable caches), which a plain free-size reading leaves out. A path that is
// not there answers no values, so `null`.
@OptIn(ExperimentalForeignApi::class)
internal actual fun freeBytesAt(path: Path): Long? {
    val key = NSURLVolumeAvailableCapacityForImportantUsageKey
    val values = NSURL.fileURLWithPath(path.toString()).resourceValuesForKeys(listOf(key), null) ?: return null
    return (values[key] as? NSNumber)?.longLongValue
}
