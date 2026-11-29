package dev.ehsanfahad.darkchamber.feature.camera.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.feature.camera.api.CaptureMode
import dev.ehsanfahad.darkchamber.feature.camera.api.FlashMode
import dev.ehsanfahad.darkchamber.feature.camera.api.RecordingProgress
import dev.ehsanfahad.darkchamber.feature.camera.api.VideoQuality
import dev.ehsanfahad.darkchamber.feature.camera.domain.DestinationTitle
import dev.ehsanfahad.darkchamber.feature.camera.domain.MicrophoneHint
import dev.ehsanfahad.darkchamber.feature.camera.domain.RecorderNotice
import dev.ehsanfahad.darkchamber.feature.camera.domain.VideoNotice
import dev.ehsanfahad.darkchamber.feature.camera.domain.roomLeft
import dev.ehsanfahad.darkchamber.feature.camera.resources.Res
import dev.ehsanfahad.darkchamber.feature.camera.resources.action_allow
import dev.ehsanfahad.darkchamber.feature.camera.resources.action_open_settings
import dev.ehsanfahad.darkchamber.feature.camera.resources.album_gone
import dev.ehsanfahad.darkchamber.feature.camera.resources.camera_denied
import dev.ehsanfahad.darkchamber.feature.camera.resources.camera_in_use
import dev.ehsanfahad.darkchamber.feature.camera.resources.camera_turned_off
import dev.ehsanfahad.darkchamber.feature.camera.resources.camera_unavailable
import dev.ehsanfahad.darkchamber.feature.camera.resources.close_camera
import dev.ehsanfahad.darkchamber.feature.camera.resources.count_empty
import dev.ehsanfahad.darkchamber.feature.camera.resources.count_items
import dev.ehsanfahad.darkchamber.feature.camera.resources.flash_auto
import dev.ehsanfahad.darkchamber.feature.camera.resources.flash_off
import dev.ehsanfahad.darkchamber.feature.camera.resources.flash_on
import dev.ehsanfahad.darkchamber.feature.camera.resources.last_shot_none
import dev.ehsanfahad.darkchamber.feature.camera.resources.last_shot_photo
import dev.ehsanfahad.darkchamber.feature.camera.resources.last_shot_video
import dev.ehsanfahad.darkchamber.feature.camera.resources.microphone_ask
import dev.ehsanfahad.darkchamber.feature.camera.resources.microphone_turned_off
import dev.ehsanfahad.darkchamber.feature.camera.resources.mode_photo
import dev.ehsanfahad.darkchamber.feature.camera.resources.mode_video
import dev.ehsanfahad.darkchamber.feature.camera.resources.out_of_space
import dev.ehsanfahad.darkchamber.feature.camera.resources.photo_capture_failed
import dev.ehsanfahad.darkchamber.feature.camera.resources.photo_save_failed
import dev.ehsanfahad.darkchamber.feature.camera.resources.quality_4k
import dev.ehsanfahad.darkchamber.feature.camera.resources.quality_description
import dev.ehsanfahad.darkchamber.feature.camera.resources.quality_hd
import dev.ehsanfahad.darkchamber.feature.camera.resources.recording_failed
import dev.ehsanfahad.darkchamber.feature.camera.resources.recording_not_enough_space
import dev.ehsanfahad.darkchamber.feature.camera.resources.recording_space_unknown
import dev.ehsanfahad.darkchamber.feature.camera.resources.recording_status
import dev.ehsanfahad.darkchamber.feature.camera.resources.recording_stopped_at_limit
import dev.ehsanfahad.darkchamber.feature.camera.resources.recording_too_short
import dev.ehsanfahad.darkchamber.feature.camera.resources.recording_without_sound
import dev.ehsanfahad.darkchamber.feature.camera.resources.saving_video
import dev.ehsanfahad.darkchamber.feature.camera.resources.saving_video_percent
import dev.ehsanfahad.darkchamber.feature.camera.resources.shutter_start_recording
import dev.ehsanfahad.darkchamber.feature.camera.resources.shutter_start_recording_waiting
import dev.ehsanfahad.darkchamber.feature.camera.resources.shutter_stop_recording
import dev.ehsanfahad.darkchamber.feature.camera.resources.shutter_take_photo
import dev.ehsanfahad.darkchamber.feature.camera.resources.size_gigabytes
import dev.ehsanfahad.darkchamber.feature.camera.resources.size_megabytes
import dev.ehsanfahad.darkchamber.feature.camera.resources.sound_off
import dev.ehsanfahad.darkchamber.feature.camera.resources.sound_on
import dev.ehsanfahad.darkchamber.feature.camera.resources.switch_camera
import dev.ehsanfahad.darkchamber.feature.camera.resources.timer_hours_minutes_seconds
import dev.ehsanfahad.darkchamber.feature.camera.resources.timer_minutes_seconds
import dev.ehsanfahad.darkchamber.feature.camera.resources.title_all_items
import dev.ehsanfahad.darkchamber.feature.camera.resources.title_unfiled
import dev.ehsanfahad.darkchamber.feature.camera.resources.torch_off
import dev.ehsanfahad.darkchamber.feature.camera.resources.torch_on
import dev.ehsanfahad.darkchamber.feature.camera.resources.video_save_failed
import dev.ehsanfahad.darkchamber.feature.camera.resources.video_saved_unfiled
import kotlin.time.Duration

/**
 * The camera's lines, in one place a test can read: each function decides which line a state calls
 * for and returns it as [Copy]; the words are in this module's `strings.xml`, and the screen resolves
 * them. Each line is written from the failure path — what is still true when the thing it describes
 * has gone wrong — and the screen picks a line from state rather than choosing one inside a layout.
 *
 * Claims this screen never makes, and the test asserts absent: that capture is silent (iOS forces a
 * shutter sound in some regions), that photos or videos never leave the vault (they will be
 * exportable), that a video is never stored unencrypted (it passes through one plaintext file in
 * app-private storage), that memory is wiped (only this code's own arrays are zeroed), or that a
 * damaged name was tampered with (a failed tag is all that is known). Space is named only where the
 * code knows it is the cause: the vault reported the disk full, the room check refused, or the
 * platform stopped at our limit.
 */
internal object CameraFormat {
    /**
     * The bar's title. [unreadableLabel] is the app's one sentence for a name that will not open,
     * handed in by the host so it is never written a second time here. `null` when there is nothing
     * true to name — an album that has left the vault, or a listing that could not be read.
     */
    fun title(
        title: DestinationTitle,
        unreadableLabel: Copy,
    ): Copy? =
        when (title) {
            DestinationTitle.AllItems -> Copy.Text(Res.string.title_all_items)
            DestinationTitle.Unfiled -> Copy.Text(Res.string.title_unfiled)
            is DestinationTitle.Album -> Copy.Verbatim(title.name)
            DestinationTitle.UnreadableAlbum -> unreadableLabel
            DestinationTitle.AlbumGone, DestinationTitle.Unknown -> null
        }

    /**
     * The count chip — the same words an album tile uses under its name, so one number reads one way
     * everywhere. `null` when the count is not known: nothing is better than a zero that is not true.
     * Nothing is a sentence of its own; any other count reads as the plural its number calls for.
     */
    fun count(count: Long?): Copy? =
        when (count) {
            null -> null
            0L -> Copy.Text(Res.string.count_empty)
            else -> Copy.Plural(Res.plurals.count_items, pluralCount(count), listOf(Copy.Number(count)))
        }

    /**
     * The message line. A photo whose save was in flight when its album went may not have been
     * saved, so only photos **already saved** are promised — and they are where an album's items go
     * when it is deleted.
     */
    fun message(message: CameraMessage): Copy =
        when (message) {
            CameraMessage.AlbumGone -> Copy.Text(Res.string.album_gone)
            CameraMessage.OutOfSpace -> Copy.Text(Res.string.out_of_space)
            CameraMessage.SaveFailed -> Copy.Text(Res.string.photo_save_failed)
            CameraMessage.CaptureFailed -> Copy.Text(Res.string.photo_capture_failed)
        }

    /**
     * What stands in for the viewfinder, and the one action that would help — or none, where no
     * action would. Permanently denied offers Settings rather than "Allow", which would do nothing,
     * and says that going there locks the vault, because it does and the user will come back to a
     * lock screen.
     */
    fun explainer(explainer: CameraExplainer): ExplainerCopy? =
        when (explainer) {
            CameraExplainer.None -> {
                null
            }

            CameraExplainer.Denied -> {
                ExplainerCopy(Copy.Text(Res.string.camera_denied), action = Copy.Text(Res.string.action_allow))
            }

            CameraExplainer.PermanentlyDenied -> {
                ExplainerCopy(
                    Copy.Text(Res.string.camera_turned_off),
                    action = Copy.Text(Res.string.action_open_settings),
                )
            }

            CameraExplainer.InUse -> {
                ExplainerCopy(Copy.Text(Res.string.camera_in_use), action = null)
            }

            CameraExplainer.Unavailable -> {
                ExplainerCopy(Copy.Text(Res.string.camera_unavailable), action = null)
            }
        }

    /**
     * The shutter is a drawing — the aperture — so it needs words to be spoken. They say what a press
     * does; the platform adds "disabled" itself. Only a record held back by a clip still saving says
     * why, because only then is the reason something the person would otherwise wait on blind.
     */
    fun shutterDescription(shutter: Shutter): Copy =
        when (shutter.kind) {
            ShutterKind.Photo -> {
                Copy.Text(Res.string.shutter_take_photo)
            }

            ShutterKind.Stop -> {
                Copy.Text(Res.string.shutter_stop_recording)
            }

            ShutterKind.Record -> {
                if (!shutter.enabled &&
                    shutter.waitingOnSave
                ) {
                    Copy.Text(Res.string.shutter_start_recording_waiting)
                } else {
                    Copy.Text(Res.string.shutter_start_recording)
                }
            }
        }

    /** A clock: `mm:ss`, and `h:mm:ss` once a clip passes an hour. Whole seconds, counted up. */
    fun timer(elapsed: Duration): Copy {
        val total = elapsed.inWholeSeconds.coerceAtLeast(0)
        val hours = total / SECONDS_PER_HOUR
        val minutes = (total % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
        val seconds = total % SECONDS_PER_MINUTE
        return if (hours > 0) {
            Copy.Text(Res.string.timer_hours_minutes_seconds, listOf(Copy.Number(hours), two(minutes), two(seconds)))
        } else {
            Copy.Text(Res.string.timer_minutes_seconds, listOf(two(minutes), two(seconds)))
        }
    }

    /**
     * A byte count in decimal units, as the phone's own storage screens use: whole megabytes below a
     * gigabyte, tenths of a gigabyte above. Rounded **down**, so "left" never claims room that is not
     * there and reads zero at the auto-stop.
     */
    fun size(bytes: Long): Copy {
        val b = bytes.coerceAtLeast(0)
        if (b < GB) return Copy.Text(Res.string.size_megabytes, listOf(Copy.Number(b / MB)))
        return Copy.Text(Res.string.size_gigabytes, listOf(Copy.Tenths(b / (GB / TENTHS))))
    }

    /**
     * The status line while recording: how long, how much is recorded, and how much is left **of this
     * clip** — measured against the limit fixed at start, not the disk's free space, so it reaches
     * zero exactly when the recording stops itself. Bytes are labelled as recorded, never as the
     * vault's size or the disk's use.
     */
    fun recordingStatus(
        progress: RecordingProgress,
        limitBytes: Long,
    ): Copy =
        Copy.Text(
            Res.string.recording_status,
            listOf(
                timer(progress.duration),
                size(progress.bytesRecorded),
                size(roomLeft(limitBytes, progress.bytesRecorded)),
            ),
        )

    /**
     * How to record with sound, said in video before the first recording. Settings, once the system
     * will not ask again, with the same warning as the camera's: going there locks the vault.
     */
    fun microphoneHint(hint: MicrophoneHint): ExplainerCopy? =
        when (hint) {
            MicrophoneHint.None -> {
                null
            }

            MicrophoneHint.Ask -> {
                ExplainerCopy(Copy.Text(Res.string.microphone_ask), action = Copy.Text(Res.string.action_allow))
            }

            MicrophoneHint.Settings -> {
                ExplainerCopy(
                    Copy.Text(Res.string.microphone_turned_off),
                    action = Copy.Text(Res.string.action_open_settings),
                )
            }
        }

    /**
     * What happened to the last recording. Space is named only where the code knows it: the room
     * check refused, or the platform stopped at our limit. Unknown free space is not called too
     * little — nobody measured it.
     */
    fun recorderNotice(notice: RecorderNotice): Copy =
        when (notice) {
            RecorderNotice.NotEnoughSpace -> Copy.Text(Res.string.recording_not_enough_space)
            RecorderNotice.SpaceUnknown -> Copy.Text(Res.string.recording_space_unknown)
            RecorderNotice.TooShort -> Copy.Text(Res.string.recording_too_short)
            RecorderNotice.StoppedAtLimit -> Copy.Text(Res.string.recording_stopped_at_limit)
            RecorderNotice.RecordingFailed -> Copy.Text(Res.string.recording_failed)
        }

    /** What happened to the last clip's save. A full disk is named only when the vault reported one. */
    fun videoNotice(notice: VideoNotice): Copy =
        when (notice) {
            VideoNotice.OutOfSpace -> Copy.Text(Res.string.out_of_space)
            VideoNotice.SaveFailed -> Copy.Text(Res.string.video_save_failed)
            VideoNotice.SavedUnfiled -> Copy.Text(Res.string.video_saved_unfiled)
        }

    fun modeLabel(mode: CaptureMode): Copy =
        when (mode) {
            CaptureMode.Photo -> Copy.Text(Res.string.mode_photo)
            CaptureMode.Video -> Copy.Text(Res.string.mode_video)
        }

    /** As the flash: the state, which a tap changes. */
    fun torchDescription(on: Boolean): Copy = Copy.Text(if (on) Res.string.torch_on else Res.string.torch_off)

    fun qualityLabel(quality: VideoQuality): Copy =
        when (quality) {
            VideoQuality.HD -> Copy.Text(Res.string.quality_hd)
            VideoQuality.UHD -> Copy.Text(Res.string.quality_4k)
        }

    fun qualityDescription(quality: VideoQuality): Copy =
        Copy.Text(Res.string.quality_description, listOf(qualityLabel(quality)))

    /** The no-sound mark is a drawing; this is what it says. */
    fun noSoundDescription(): Copy = Copy.Text(Res.string.recording_without_sound)

    /**
     * The microphone toggle, as the flash: the state, which a tap changes. It says what the next
     * recording will get, so a refused microphone reads "off" whatever the toggle was set to.
     */
    fun soundDescription(toggle: MicrophoneToggle): Copy =
        Copy.Text(if (toggle.soundOn) Res.string.sound_on else Res.string.sound_off)

    fun flipDescription(): Copy = Copy.Text(Res.string.switch_camera)

    /** Names the state, not the action: the control cycles, and what is spoken is what will happen. */
    fun flashDescription(mode: FlashMode): Copy =
        when (mode) {
            FlashMode.Off -> Copy.Text(Res.string.flash_off)
            FlashMode.Auto -> Copy.Text(Res.string.flash_auto)
            FlashMode.On -> Copy.Text(Res.string.flash_on)
        }

    fun closeDescription(): Copy = Copy.Text(Res.string.close_camera)

    /** The last-shot tile does nothing when touched, so it is described, not labelled as a button. */
    fun lastShotDescription(lastShot: LastShot?): Copy =
        when (lastShot?.kind) {
            null -> Copy.Text(Res.string.last_shot_none)
            CaptureMode.Photo -> Copy.Text(Res.string.last_shot_photo)
            CaptureMode.Video -> Copy.Text(Res.string.last_shot_video)
        }

    /** The tile's ring, spoken: a percentage only when there is a size to measure it against. */
    fun savingDescription(progress: Float?): Copy =
        if (progress == null) {
            Copy.Text(Res.string.saving_video)
        } else {
            Copy.Text(Res.string.saving_video_percent, listOf(Copy.Number((progress * PERCENT).toLong())))
        }

    /** The notice line, in each source's own words — one wording per event, wherever it is shown. */
    fun notice(notice: CameraNotice): Copy =
        when (notice) {
            is CameraNotice.Photo -> message(notice.message)
            is CameraNotice.Recording -> recorderNotice(notice.notice)
            is CameraNotice.Saving -> videoNotice(notice.notice)
        }

    /** A plural's form chooser takes an Int; a count past it still reads in the "many" form. */
    private fun pluralCount(count: Long): Int = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** A clock's minutes or seconds, always two digits. */
    private fun two(n: Long): Copy = Copy.Number(n, minDigits = 2)

    private const val MB = 1_000_000L
    private const val GB = 1_000_000_000L
    private const val TENTHS = 10
    private const val PERCENT = 100
    private const val SECONDS_PER_MINUTE = 60
    private const val SECONDS_PER_HOUR = 3600
}

/** An explainer's sentence, and its one action if there is one that would help. */
internal data class ExplainerCopy(
    val text: Copy,
    val action: Copy?,
)
