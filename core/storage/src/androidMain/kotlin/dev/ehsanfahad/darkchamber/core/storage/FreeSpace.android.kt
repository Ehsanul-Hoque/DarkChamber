package dev.ehsanfahad.darkchamber.core.storage

import kotlinx.io.files.Path
import java.io.File

// `File.usableSpace` is the volume's statvfs reading for this app — what `StatFs.availableBytes` gives — and, unlike
// `StatFs`, it runs in the host tests too. It answers 0 for a path that is not there, so that case is asked first.
internal actual fun freeBytesAt(path: Path): Long? {
    val file = File(path.toString())
    return if (file.exists()) file.usableSpace else null
}
