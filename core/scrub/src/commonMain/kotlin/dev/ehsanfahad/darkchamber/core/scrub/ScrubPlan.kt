package dev.ehsanfahad.darkchamber.core.scrub

/** The formats the scrubber cleans, recognised from a file's bytes — never from its name or MIME type. */
enum class ScrubFormat {
    Jpeg,
    Png,

    /** A HEIF image (HEIC and its relatives); AVIF is not cleaned. */
    Heif,

    /** An MP4-family or QuickTime movie, or MP4-family audio (M4A, M4B). */
    Movie,
}

/**
 * A kind of detail found in a file and removed by its plan — what the export dialog lists. A category is
 * reported only where the scrubber parsed the field that holds it; a block dropped without being read is
 * [Other].
 */
enum class ScrubCategory {
    Location,
    CameraMakeModel,
    DateTaken,
    Software,
    OwnerSerial,

    /**
     * Pictures besides the main one: a thumbnail in a JPEG's Exif or JFIF header, MPF's secondary images, and an
     * image or video found after a JPEG's or PNG's end — a motion photo's clip, a second picture.
     */
    ExtraImages,

    /** A dropped block whose fields were not parsed one by one. */
    Other,
}

/**
 * One change to the file: the bytes from [start] up to [end] (exclusive) are replaced by [replacement]. One
 * shape covers every edit — a drop has an empty [replacement], an overwrite in place one as long as the
 * range, and an insertion has [start] equal to [end].
 */
class ScrubEdit(
    val start: Long,
    val end: Long,
    val replacement: ByteArray,
)

/** What cleaning a file means: its [edits], in file order, and the [categories] they remove. */
class ScrubPlan(
    val format: ScrubFormat,
    val edits: List<ScrubEdit>,
    val categories: Set<ScrubCategory>,
)

/** Why a file of a format the scrubber cleans could not be planned. */
enum class CouldNotCleanReason {
    /** The structure is damaged or not what the format allows. */
    Malformed,

    /** The structure passed a limit the scrubber sets on untrusted input (depth, counts, bytes read). */
    LimitExceeded,

    /** A video carries a timed metadata track, which the scrubber does not remove. */
    TimedMetadataTrack,

    /**
     * The file holds a block the scrubber does not know, which may carry details it cannot remove — a raw photo
     * kept in a movie's shape keeps its maker notes and location this way, and a motion photo its video.
     */
    UnknownBlock,
}

/** What planning a file found. */
sealed interface ScrubAnswer {
    /** The file can be cleaned by [plan]. */
    class Cleanable(
        val plan: ScrubPlan,
    ) : ScrubAnswer

    /** Not a format the scrubber cleans: it can only leave as it is stored. */
    data object NotCleaned : ScrubAnswer

    /** A format the scrubber cleans, but this file could not be planned. */
    data class CouldNotClean(
        val reason: CouldNotCleanReason,
    ) : ScrubAnswer
}
