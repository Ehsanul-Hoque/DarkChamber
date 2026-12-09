package dev.ehsanfahad.darkchamber.core.storage

import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.model.map
import kotlinx.io.RawSink
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.readByteArray
import kotlinx.io.write

/**
 * The shared copies' area, `<root>/shared/`: one plaintext copy per file the user shares or opens in another app,
 * kept until a deadline the user chose.
 *
 * ```
 * shared/
 *  ├─ <token>/<name>     one copy, under the item's own name (the receiving app shows it)
 *  └─ …
 * ```
 *
 * Each copy sits in a folder of its own, so two items with one name can leave together without either taking a
 * changed name. The folder's token is random and carries nothing about the copy.
 *
 * **Not `tmp/`, on purpose.** `tmp/` is purged on every lock, and a share locks the vault the moment an app is picked
 * — while the receiving app may still be reading. So [VaultStorage.purgeTmp] never reaches here; what removes a copy
 * is its own deadline, the user's "delete now", or the share's own end. Not encrypted either: the area holds exactly
 * what the user is handing out.
 */
@Suppress("TooGenericExceptionCaught") // The filesystem throws what it likes per platform; every failure is an Outcome.
class SharedCopies internal constructor(
    private val dir: Path,
    private val fs: FileSystem,
    // Where folder names come from — a parameter only so a test can force a collision.
    private val nextToken: () -> String,
    // The platform's free-space reading — a parameter only so a test can set the answer.
    private val freeBytes: (Path) -> Long? = ::freeBytesAt,
) {
    init {
        // Best effort: storage is constructed on every open of the vault, and a damaged area must not stop the vault
        // opening. Every operation below reports its own failure instead.
        try {
            fs.createDirectories(dir)
        } catch (_: Exception) {
            // reported by the first operation that needs the folder
        }
    }

    /**
     * Creates an empty copy named [name] in a folder of its own; the caller writes it through [SharedCopy.sink].
     * `Err(Storage.Full)` when the platform says there is no room for the folder, `Err(Io)` for any other failure.
     *
     * @param name the file name the receiving app will show — already made safe by the caller. Anything that could
     *   name another folder (a separator, `.` or `..`, a NUL, nothing at all) is refused outright.
     */
    fun create(name: String): Outcome<SharedCopy> {
        require(isPlainName(name)) { "unsupported shared copy name" }
        return try {
            var folder = Path(dir, nextToken())
            while (fs.exists(folder)) folder = Path(dir, nextToken())
            fs.createDirectories(folder)
            // kotlinx-io's JVM createDirectories ignores a refused mkdirs, so a folder that was never made would pass
            // here and fail later, at the write, with its cause gone. Check it exists.
            check(fs.metadataOrNull(folder)?.isDirectory == true) { "shared copy folder not created" }
            Outcome.Ok(SharedCopy(Path(folder, name), fs))
        } catch (e: Exception) {
            Outcome.Err(writeFailure(e))
        }
    }

    /**
     * Whether copies of [sizes] fit on the area's volume with room to spare ([SHARE_HEADROOM_BYTES]) — asked before
     * any copy is written. `false` when the free space cannot be read. A full disk mid-write is still possible (another
     * app writes too) and is answered by the write itself.
     */
    fun hasRoomFor(sizes: List<Long>): Boolean = fitsWithHeadroom(sizes, freeBytes(dir))

    /** Every copy in the area — each folder's file, whether or not its writing finished. */
    fun list(): Outcome<List<SharedCopy>> =
        try {
            Outcome.Ok(
                fs
                    .list(dir)
                    .filter { fs.metadataOrNull(it)?.isDirectory == true }
                    .flatMap { folder -> fs.list(folder) }
                    .map { SharedCopy(it, fs) },
            )
        } catch (e: Exception) {
            Outcome.Err(VaultError.Io(e))
        }

    /** Deletes every copy, every folder and the deadline, leaving the empty `shared/` itself. */
    fun deleteAll(): Outcome<Unit> =
        try {
            for (entry in fs.list(dir)) deleteRecursively(fs, entry)
            Outcome.Ok(Unit)
        } catch (e: Exception) {
            Outcome.Err(VaultError.Io(e))
        }

    /**
     * The deadline, in epoch milliseconds: when every copy here is to be gone. `null` when there is none, or when the
     * file holds anything but a plain non-negative number — and [deleteIfPast] treats `null` as already past.
     */
    fun deadline(): Long? =
        try {
            if (fs.metadataOrNull(deadlineFile) == null) {
                null
            } else {
                val bytes = fs.source(deadlineFile).buffered().use { it.readByteArray() }
                val text = bytes.decodeToString()
                // Digits only: no sign, no spaces. An empty text fails toLongOrNull, a number past Long's range too.
                text.takeIf { it.all(Char::isDigit) }?.toLongOrNull()
            }
        } catch (_: Exception) {
            null
        }

    /**
     * Writes the deadline, replacing any earlier one — through a temporary file moved into place, so a crash
     * mid-write leaves either the old deadline or the new one, never a torn number (which would read as none, and
     * delete copies a receiving app may still be reading).
     */
    fun setDeadline(epochMillis: Long): Outcome<Unit> {
        require(epochMillis >= 0) { "negative deadline" }
        val tmp = Path(dir, "deadline.tmp")
        return try {
            fs.sink(tmp).buffered().use { it.write(epochMillis.toString().encodeToByteArray()) }
            fs.atomicMove(tmp, deadlineFile)
            Outcome.Ok(Unit)
        } catch (e: Exception) {
            try {
                fs.delete(tmp, mustExist = false)
            } catch (_: Exception) {
                // best-effort cleanup — report the original failure
            }
            Outcome.Err(writeFailure(e))
        }
    }

    /**
     * The start-up rule: deletes everything unless the deadline is still ahead of [nowMillis] **and** copies remain.
     * Answers the deadline kept, so the caller can schedule the deletion again, or `null` when the area is now
     * empty. A missing or unreadable deadline counts as past — a copy nobody can say the end of is not kept.
     *
     * @param latestMillis the furthest a genuine deadline can be: now plus the longest time a share may keep its
     *   copies. A deadline beyond it means the clock was set back since it was written (or the file was changed),
     *   and is not believed.
     */
    fun deleteIfPast(
        nowMillis: Long,
        latestMillis: Long,
    ): Outcome<Long?> {
        val deadline = deadline()
        val copies =
            when (val listed = list()) {
                is Outcome.Ok -> listed.value
                is Outcome.Err -> return listed
            }
        val keep = deadline != null && deadline > nowMillis && deadline <= latestMillis && copies.isNotEmpty()
        return if (keep) Outcome.Ok(deadline) else deleteAll().map { null }
    }

    private val deadlineFile get() = Path(dir, "deadline")

    private fun isPlainName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == Char(0) }
}

/**
 * One shared copy: a file in a folder of its own under `shared/`, handed out by [SharedCopies.create]. It holds
 * plaintext from the first byte written, so its owner deletes it when its share ends early; the deadline and the
 * start-up check are the backstop, not the plan.
 */
@Suppress("TooGenericExceptionCaught") // As SharedCopies: every failure to delete is an Outcome.
class SharedCopy internal constructor(
    /** Where the copy is, for the platform's hand-off. Never logged (hard rule 4): it holds the item's name. */
    val path: Path,
    private val fs: FileSystem,
) {
    /** A sink writing the copy's bytes from the start. Throws as the filesystem does. */
    fun sink(): RawSink = fs.sink(path)

    /** Removes the copy and its folder; idempotent. */
    fun delete(): Outcome<Unit> =
        try {
            // A copy always sits in a folder of its own (SharedCopies.create), so its folder goes with it.
            deleteRecursively(fs, path.parent ?: path)
            Outcome.Ok(Unit)
        } catch (e: Exception) {
            Outcome.Err(VaultError.Io(e))
        }
}

/** Deletes [path] and, for a folder, everything under it; a missing path is not an error. */
internal fun deleteRecursively(
    fs: FileSystem,
    path: Path,
) {
    val md = fs.metadataOrNull(path) ?: return
    if (md.isDirectory) {
        for (child in fs.list(path)) deleteRecursively(fs, child)
    }
    fs.delete(path, mustExist = false)
}
