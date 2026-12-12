package dev.ehsanfahad.darkchamber.core.model

/**
 * The vocabulary for telling the user that something did not get saved where they asked: a photo or
 * video they took that did not land in the vault, or a file they exported that did not finish in the
 * folder they chose. It lives here, where every feature can reach it, because what reports a loss (a
 * feature's own queue or export) and what says so (the app, after the next unlock) are in different
 * modules — and the report has to outlive the session teardown that usually causes it.
 *
 * **Counts, kinds and reasons only.** Never an id, a name, an album, a folder or anything derived
 * from what was being saved: a loss is told after a lock, from somewhere the lock does not reach, so
 * it may carry nothing a lock should have taken with it.
 */
enum class NotSavedKind {
    /** A photo the camera took, on its way into the vault. */
    Photo,

    /** A video the camera recorded, on its way into the vault. */
    Video,

    /** A vault item on its way out, to the folder the user exported it to. */
    Export,

    /**
     * A share's copies on their way to another app (Share, or Open in…). All or nothing: a share stopped partway
     * hands nothing over, so it is told once, whatever the count.
     */
    Share,
}

/**
 * Why. A reason is named only where the code knows it: [OutOfSpace] only from
 * `VaultError.Storage.Full`, [TooShort] only from a recording that captured no frames,
 * [CouldNotVerify] only from a failed integrity check, and everything the code cannot name is
 * [CouldNotSave].
 *
 * Not every reason fits every kind: [TooShort] and [SavedUnfiled] are the camera's, [CouldNotVerify]
 * is an export's. A report of a reason that does not fit its kind is kept but never shown.
 */
enum class NotSavedReason {
    /** The vault locked first, and a lock never waits for a save or an export. */
    Locked,

    /** The platform reported no space left at the write. */
    OutOfSpace,

    /** A recording ended before its first frame, so there was nothing to keep. */
    TooShort,

    /** Anything else: no cause is claimed. */
    CouldNotSave,

    /**
     * An export's item failed its integrity check while it was being read, so what was written of it
     * was not kept. The check cannot tell tampering from decay, so the line says only that the file
     * may have changed — news the result screen would have given, had a lock not taken it away.
     */
    CouldNotVerify,

    /**
     * Not a loss: the item **was** saved, but unfiled, because its album was deleted while it was
     * being saved. Reported the same way because it is the same kind of news — where something went
     * differs from where it was aimed, and the screen that would have said so may be gone.
     */
    SavedUnfiled,
}

/** Where a feature reports what did not make it; the app keeps and shows it. */
fun interface NotSavedReporter {
    fun report(
        kind: NotSavedKind,
        reason: NotSavedReason,
        count: Int,
    )
}
