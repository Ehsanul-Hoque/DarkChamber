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
 *  ├─ <share>/<copy>/<name>   one copy, under the item's own name (the receiving app shows it)
 *  ├─ …
 *  └─ deadline                when the copies are to be gone
 * ```
 *
 * Each share's copies sit in a folder of their own ([SharedShare]), so a deadline that is not a share's can leave it
 * alone while it is still written or offered. Each copy sits in a folder of its own, so two items with one name can
 * leave together without either taking a changed name. The folders' names are random and carry nothing about the
 * copies.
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
     * A new share: its folder's name ([SharedShare.id]) is chosen now, the folder itself made with its first copy. The
     * name is one no folder here has, so the caller can name the share — to spare it from a deadline
     * ([deleteIfPast]) — before any copy of it exists.
     */
    fun beginShare(): SharedShare {
        var id = nextToken()
        while (isTaken(id)) id = nextToken()
        return SharedShare(Path(dir, id), fs, nextToken)
    }

    // Best effort: an area that cannot be read takes the name as it is, and its first copy reports the failure.
    private fun isTaken(id: String): Boolean =
        try {
            fs.exists(Path(dir, id))
        } catch (_: Exception) {
            false
        }

    /**
     * Whether copies of [sizes] fit on the area's volume with room to spare ([SHARE_HEADROOM_BYTES]) — asked before
     * any copy is written. `false` when the free space cannot be read. A full disk mid-write is still possible (another
     * app writes too) and is answered by the write itself.
     */
    fun hasRoomFor(sizes: List<Long>): Boolean = fitsWithHeadroom(sizes, freeBytes(dir))

    /** Every copy in the area — each share's copy folders' files, whether or not their writing finished. */
    fun list(): Outcome<List<SharedCopy>> =
        try {
            Outcome.Ok(
                folders(dir)
                    .flatMap(::folders)
                    .flatMap { folder -> fs.list(folder) }
                    .map { SharedCopy(it, fs) },
            )
        } catch (e: Exception) {
            Outcome.Err(VaultError.Io(e))
        }

    private fun folders(parent: Path): List<Path> =
        fs.list(parent).filter { fs.metadataOrNull(it)?.isDirectory == true }

    /** Deletes every copy, every folder and the deadline, leaving the empty `shared/` itself. */
    fun deleteAll(): Outcome<Unit> = deleteAllBut(emptySet())

    /**
     * Deletes everything in the area but the folders of the shares named in [spare] — the deadline first, so a
     * deletion that fails part-way leaves copies with no deadline, which the next start deletes.
     */
    private fun deleteAllBut(spare: Set<String>): Outcome<Unit> =
        try {
            fs.delete(deadlineFile, mustExist = false)
            for (entry in fs.list(dir)) {
                if (entry.name !in spare) deleteRecursively(fs, entry)
            }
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
     * Answers the deadline kept, so the caller can schedule the deletion again, or `null` when nothing is kept to a
     * deadline any more. A missing or unreadable deadline counts as past — a copy nobody can say the end of is not
     * kept.
     *
     * @param latestMillis the furthest a genuine deadline can be: now plus the longest time a share may keep its
     *   copies. A deadline beyond it means the clock was set back since it was written (or the file was changed),
     *   and is not believed.
     * @param spare the shares ([SharedShare.id]) still being written or waiting for an app to be picked: the deadline
     *   is not theirs, so their folders are left alone, and their copies keep no deadline alive. None at a start —
     *   no share waits in a process just begun.
     */
    fun deleteIfPast(
        nowMillis: Long,
        latestMillis: Long,
        spare: Set<String> = emptySet(),
    ): Outcome<Long?> {
        val deadline = deadline()
        val copies =
            when (val listed = list()) {
                is Outcome.Ok -> listed.value.filter { it.shareId !in spare }
                is Outcome.Err -> return listed
            }
        val keep = deadline != null && deadline > nowMillis && deadline <= latestMillis && copies.isNotEmpty()
        return if (keep) Outcome.Ok(deadline) else deleteAllBut(spare).map { null }
    }

    private val deadlineFile get() = Path(dir, "deadline")
}

/**
 * One share's copies — a Share or an Open in… — in a folder of their own, `shared/<id>/`, so a deadline that is not
 * this share's can leave it alone while it is still written or offered ([SharedCopies.deleteIfPast]'s `spare`).
 * The folder is made with the first copy.
 */
@Suppress("TooGenericExceptionCaught") // As SharedCopies: every failure is an Outcome.
class SharedShare internal constructor(
    private val folder: Path,
    private val fs: FileSystem,
    private val nextToken: () -> String,
) {
    /** The share's folder name: random, and carrying nothing about the copies. */
    val id: String get() = folder.name

    /**
     * Creates an empty copy named [name] in a folder of its own inside the share's; the caller writes it through
     * [SharedCopy.sink]. `Err(Storage.Full)` when the platform says there is no room for the folder, `Err(Io)` for
     * any other failure.
     *
     * @param name the file name the receiving app will show — already made safe by the caller. Anything that could
     *   name another folder (a separator, `.` or `..`, a NUL, nothing at all) is refused outright.
     */
    fun create(name: String): Outcome<SharedCopy> {
        require(isPlainName(name)) { "unsupported shared copy name" }
        return try {
            var copyFolder = Path(folder, nextToken())
            while (fs.exists(copyFolder)) copyFolder = Path(folder, nextToken())
            fs.createDirectories(copyFolder)
            // kotlinx-io's JVM createDirectories ignores a refused mkdirs, so a folder that was never made would pass
            // here and fail later, at the write, with its cause gone. Check it exists.
            check(fs.metadataOrNull(copyFolder)?.isDirectory == true) { "shared copy folder not created" }
            Outcome.Ok(SharedCopy(Path(copyFolder, name), fs))
        } catch (e: Exception) {
            Outcome.Err(writeFailure(e))
        }
    }

    private fun isPlainName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == Char(0) }
}

/**
 * One shared copy: a file in a folder of its own inside its share's, `shared/<share>/<copy>/<name>`, handed out by
 * [SharedShare.create]. It holds plaintext from the first byte written, so its owner deletes it when its share ends
 * early; the deadline and the start-up check are the backstop, not the plan.
 */
@Suppress("TooGenericExceptionCaught") // As SharedCopies: every failure to delete is an Outcome.
class SharedCopy internal constructor(
    /** Where the copy is, for the platform's hand-off. Never logged (hard rule 4): it holds the item's name. */
    val path: Path,
    private val fs: FileSystem,
) {
    /** The share the copy belongs to ([SharedShare.id]). */
    internal val shareId: String? get() = path.parent?.parent?.name

    /** A sink writing the copy's bytes from the start. Throws as the filesystem does. */
    fun sink(): RawSink = fs.sink(path)

    /** Removes the copy and its folder — and the share's folder, once its last copy is gone; idempotent. */
    fun delete(): Outcome<Unit> =
        try {
            val copyFolder = path.parent ?: path
            deleteRecursively(fs, copyFolder)
            copyFolder.parent?.let(::deleteIfEmpty)
            Outcome.Ok(Unit)
        } catch (e: Exception) {
            Outcome.Err(VaultError.Io(e))
        }

    // Tidying only: the copy is gone either way. The share may be creating its next copy right now, and then its folder
    // is not empty, or no longer — either is fine; whatever is left goes with the area's next deletion.
    private fun deleteIfEmpty(shareFolder: Path) {
        try {
            if (fs.list(shareFolder).isEmpty()) fs.delete(shareFolder, mustExist = false)
        } catch (_: Exception) {
            // left for the area's next deletion
        }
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
