package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.feature.vault.api.AlbumTileName
import dev.ehsanfahad.darkchamber.feature.vault.api.FormatNote
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItem
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItemMeta
import dev.ehsanfahad.darkchamber.feature.vault.api.PlayerKind
import dev.ehsanfahad.darkchamber.feature.vault.api.ScreenOrientation
import dev.ehsanfahad.darkchamber.feature.vault.api.TrackNote
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerNotice
import dev.ehsanfahad.darkchamber.feature.vault.api.ViewerPage
import dev.ehsanfahad.darkchamber.feature.vault.api.label
import dev.ehsanfahad.darkchamber.feature.vault.resources.Res
import dev.ehsanfahad.darkchamber.feature.vault.resources.back
import dev.ehsanfahad.darkchamber.feature.vault.resources.cancel
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_count
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_explanation_files
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_explanation_one_file
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_files_question
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_this_file_question
import dev.ehsanfahad.darkchamber.feature.vault.resources.deleting
import dev.ehsanfahad.darkchamber.feature.vault.resources.detail_added
import dev.ehsanfahad.darkchamber.feature.vault.resources.detail_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.detail_name
import dev.ehsanfahad.darkchamber.feature.vault.resources.detail_size
import dev.ehsanfahad.darkchamber.feature.vault.resources.detail_type
import dev.ehsanfahad.darkchamber.feature.vault.resources.details
import dev.ehsanfahad.darkchamber.feature.vault.resources.fast_scroll_line
import dev.ehsanfahad.darkchamber.feature.vault.resources.fast_scroll_page
import dev.ehsanfahad.darkchamber.feature.vault.resources.files_deleted
import dev.ehsanfahad.darkchamber.feature.vault.resources.format_note_not_json
import dev.ehsanfahad.darkchamber.feature.vault.resources.format_note_too_complex
import dev.ehsanfahad.darkchamber.feature.vault.resources.format_note_too_large
import dev.ehsanfahad.darkchamber.feature.vault.resources.hide_controls
import dev.ehsanfahad.darkchamber.feature.vault.resources.image_bare
import dev.ehsanfahad.darkchamber.feature.vault.resources.image_described
import dev.ehsanfahad.darkchamber.feature.vault.resources.jump_empty
import dev.ehsanfahad.darkchamber.feature.vault.resources.jump_field_label
import dev.ehsanfahad.darkchamber.feature.vault.resources.jump_go
import dev.ehsanfahad.darkchamber.feature.vault.resources.jump_not_a_number
import dev.ehsanfahad.darkchamber.feature.vault.resources.jump_out_of_range
import dev.ehsanfahad.darkchamber.feature.vault.resources.jump_title
import dev.ehsanfahad.darkchamber.feature.vault.resources.landscape
import dev.ehsanfahad.darkchamber.feature.vault.resources.level
import dev.ehsanfahad.darkchamber.feature.vault.resources.link_leaves
import dev.ehsanfahad.darkchamber.feature.vault.resources.link_locks
import dev.ehsanfahad.darkchamber.feature.vault.resources.link_not_opened
import dev.ehsanfahad.darkchamber.feature.vault.resources.link_open
import dev.ehsanfahad.darkchamber.feature.vault.resources.link_site
import dev.ehsanfahad.darkchamber.feature.vault.resources.link_title
import dev.ehsanfahad.darkchamber.feature.vault.resources.not_in_an_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.nothing_deleted
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_cant_play
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_cant_show
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_couldnt_open
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_needs_update
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_not_text
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_not_viewable
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_password_protected
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_stopped_unverified
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_too_large
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_unreadable
import dev.ehsanfahad.darkchamber.feature.vault.resources.page_unverified
import dev.ehsanfahad.darkchamber.feature.vault.resources.pause
import dev.ehsanfahad.darkchamber.feature.vault.resources.pdf_indicator
import dev.ehsanfahad.darkchamber.feature.vault.resources.pdf_indicator_loading
import dev.ehsanfahad.darkchamber.feature.vault.resources.pdf_indicator_spoken
import dev.ehsanfahad.darkchamber.feature.vault.resources.pdf_page
import dev.ehsanfahad.darkchamber.feature.vault.resources.pdf_page_not_shown
import dev.ehsanfahad.darkchamber.feature.vault.resources.pdf_page_not_shown_spoken
import dev.ehsanfahad.darkchamber.feature.vault.resources.pdf_pages_loading
import dev.ehsanfahad.darkchamber.feature.vault.resources.play
import dev.ehsanfahad.darkchamber.feature.vault.resources.play_again
import dev.ehsanfahad.darkchamber.feature.vault.resources.play_time
import dev.ehsanfahad.darkchamber.feature.vault.resources.play_time_hours
import dev.ehsanfahad.darkchamber.feature.vault.resources.play_times
import dev.ehsanfahad.darkchamber.feature.vault.resources.player_audio
import dev.ehsanfahad.darkchamber.feature.vault.resources.player_video
import dev.ehsanfahad.darkchamber.feature.vault.resources.portrait
import dev.ehsanfahad.darkchamber.feature.vault.resources.position
import dev.ehsanfahad.darkchamber.feature.vault.resources.seek_label
import dev.ehsanfahad.darkchamber.feature.vault.resources.seek_state
import dev.ehsanfahad.darkchamber.feature.vault.resources.show_as_written
import dev.ehsanfahad.darkchamber.feature.vault.resources.show_controls
import dev.ehsanfahad.darkchamber.feature.vault.resources.show_formatted
import dev.ehsanfahad.darkchamber.feature.vault.resources.skip_back_action
import dev.ehsanfahad.darkchamber.feature.vault.resources.skip_back_feedback
import dev.ehsanfahad.darkchamber.feature.vault.resources.skip_forward_action
import dev.ehsanfahad.darkchamber.feature.vault.resources.skip_forward_feedback
import dev.ehsanfahad.darkchamber.feature.vault.resources.speed
import dev.ehsanfahad.darkchamber.feature.vault.resources.speed_description
import dev.ehsanfahad.darkchamber.feature.vault.resources.task_done
import dev.ehsanfahad.darkchamber.feature.vault.resources.task_not_done
import dev.ehsanfahad.darkchamber.feature.vault.resources.text_view_formatted
import dev.ehsanfahad.darkchamber.feature.vault.resources.text_view_plain
import dev.ehsanfahad.darkchamber.feature.vault.resources.track_no_picture
import dev.ehsanfahad.darkchamber.feature.vault.resources.track_no_sound
import dev.ehsanfahad.darkchamber.feature.vault.resources.turn_to_landscape
import dev.ehsanfahad.darkchamber.feature.vault.resources.turn_to_portrait
import dev.ehsanfahad.darkchamber.feature.vault.resources.type_audio
import dev.ehsanfahad.darkchamber.feature.vault.resources.type_file
import dev.ehsanfahad.darkchamber.feature.vault.resources.type_image
import dev.ehsanfahad.darkchamber.feature.vault.resources.type_pdf
import dev.ehsanfahad.darkchamber.feature.vault.resources.type_text
import dev.ehsanfahad.darkchamber.feature.vault.resources.type_video
import dev.ehsanfahad.darkchamber.feature.vault.resources.type_with_format
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import kotlin.math.roundToInt

/**
 * The viewer's lines, in one place a test can read: each function decides which line a state calls
 * for and returns it as [Copy]; the words are in this module's `strings.xml`, and the screens resolve
 * them. Every line is written from the failure path (hard rule 6).
 *
 * A sentence for exactly one file ("Delete this file?") is a separate line chosen here; a plural
 * resource is used only where the number is printed. Numbers — counts, times, pages, speeds — are
 * passed as [Copy.Number] and its kin, so their digits come from one place.
 */
internal object ViewerFormat {
    /**
     * What a page says in place of a picture — `null` for the picture itself and for the wait.
     *
     * - **No viewer yet.** Nothing was read, so nothing is known about the bytes: it does not call the
     *   file safe or intact, and it does not promise when a viewer arrives.
     * - **Too large / can't show.** The file may be perfectly sound; the limit is this device and this
     *   screen. Neither line may sound like damage.
     * - **Unverified.** A failed integrity check is all that is known. It cannot tell decay from
     *   interference, so it names neither — it says the file may have changed, which both would be —
     *   and that none of it is shown, which is the rule: never render part of an unverified file.
     * - **Stopped unverified.** A clip refused partway through playing: every part that played was a
     *   verified chunk, and playback stopped at the first that was not. So it says playback stopped —
     *   never that none of it was shown, which would be false — and, as above, names no cause.
     * - **A PDF's password / unreadable.** Both were read and verified, so neither may sound like
     *   damage. A password is the document's own lock, and there is nowhere here to type it. A renderer
     *   that will not read a verified file is the renderer's limit: the line says the file is unchanged
     *   since it was saved — the vault checked exactly that — and names no cause it was not told.
     * - **Not text.** Read and verified, so not damage: the file is unchanged. Why it is not text — another
     *   encoding, or not text at all — is not known, so it names neither.
     * - **Couldn't open.** Why is not known, so no why.
     */
    fun pageMessage(page: ViewerPage): Copy? =
        when (page) {
            ViewerPage.Loading, ViewerPage.Picture, is ViewerPage.Media, is ViewerPage.Pdf, is ViewerPage.Text -> null
            ViewerPage.NotText -> line(Res.string.page_not_text)
            is ViewerPage.NotViewable -> line(Res.string.page_not_viewable)
            ViewerPage.TooLarge -> line(Res.string.page_too_large)
            ViewerPage.CantShow -> line(Res.string.page_cant_show)
            ViewerPage.CantPlay -> line(Res.string.page_cant_play)
            ViewerPage.PasswordProtected -> line(Res.string.page_password_protected)
            ViewerPage.Unreadable -> line(Res.string.page_unreadable)
            ViewerPage.Unverified -> line(Res.string.page_unverified)
            ViewerPage.StoppedUnverified -> line(Res.string.page_stopped_unverified)
            ViewerPage.NeedsUpdate -> line(Res.string.page_needs_update)
            ViewerPage.CouldntOpen -> line(Res.string.page_couldnt_open)
        }

    /**
     * Whether a page offers Open in…: only for a kind this viewer has no viewer for. A page with its own news — too
     * large, a failed check, a newer version, a file it could not show — says what it says, and Export is in the bar.
     */
    fun offersOpenIn(page: ViewerPage): Boolean = page is ViewerPage.NotViewable

    /**
     * The note on a page that plays in part. The device is the limit, as on [ViewerPage.CantPlay]: it
     * says what is missing and where the limit is, and nothing about the file's state.
     */
    fun trackNote(note: TrackNote): Copy =
        when (note) {
            TrackNote.NoPicture -> line(Res.string.track_no_picture)
            TrackNote.NoSound -> line(Res.string.track_no_sound)
        }

    // ---- the player ------------------------------------------------------------------------------

    /** A time on the clock a player shows: "0:42", "12:05", "1:02:03". */
    fun playTime(ms: Long): Copy {
        val seconds = ms.coerceAtLeast(0L) / 1_000L
        val hours = seconds / 3_600L
        val minutes = seconds / 60L % 60L
        val secs = Copy.Number(seconds % 60L, minDigits = 2)
        return if (hours > 0L) {
            line(Res.string.play_time_hours, Copy.Number(hours), Copy.Number(minutes, minDigits = 2), secs)
        } else {
            line(Res.string.play_time, Copy.Number(minutes), secs)
        }
    }

    /** Elapsed and total under the seek bar, "0:42 / 1:51"; the elapsed time alone until the total is known. */
    fun playTimes(
        positionMs: Long,
        durationMs: Long?,
    ): Copy =
        if (durationMs == null) {
            playTime(positionMs)
        } else {
            line(Res.string.play_times, playTime(positionMs), playTime(durationMs))
        }

    /** What the seek bar says it stands at, to a screen reader: "0:42 of 1:51". */
    fun seekState(
        positionMs: Long,
        durationMs: Long?,
    ): Copy =
        if (durationMs == null) {
            playTime(positionMs)
        } else {
            line(Res.string.seek_state, playTime(positionMs), playTime(durationMs))
        }

    fun seekLabel(): Copy = line(Res.string.seek_label)

    /**
     * A speed as the setting and the hold show it: "0.5×", "1×", "1.25×" — no trailing zeros, so the
     * number is whole, in tenths or in hundredths, whichever writes it shortest.
     */
    fun speed(speed: Float): Copy {
        val hundredths = (speed * HUNDRED).roundToInt()
        val number =
            when {
                hundredths % HUNDRED == 0 -> Copy.Number((hundredths / HUNDRED).toLong())
                hundredths % TEN == 0 -> Copy.Tenths((hundredths / TEN).toLong())
                else -> Copy.Hundredths(hundredths.toLong())
            }
        return line(Res.string.speed, number)
    }

    /** The speed setting, to a screen reader. */
    fun speedDescription(speed: Float): Copy = line(Res.string.speed_description, speed(speed))

    /** The centre control's words: what pressing it does. */
    fun centreControl(control: CentreControl): Copy =
        when (control) {
            CentreControl.Play -> line(Res.string.play)
            CentreControl.Pause -> line(Res.string.pause)
            CentreControl.Replay -> line(Res.string.play_again)
        }

    /** The orientation button's label: where it turns the screen. */
    fun orientationLabel(target: ScreenOrientation): Copy =
        if (target == ScreenOrientation.Landscape) line(Res.string.landscape) else line(Res.string.portrait)

    /** The orientation button, to a screen reader: a sentence of its own, never the label lower-cased. */
    fun orientationDescription(target: ScreenOrientation): Copy =
        if (target == ScreenOrientation.Landscape) {
            line(Res.string.turn_to_landscape)
        } else {
            line(Res.string.turn_to_portrait)
        }

    /** What a double tap shows as it moves: "+10 s", "−10 s". */
    fun skipFeedback(forward: Boolean): Copy =
        line(
            if (forward) Res.string.skip_forward_feedback else Res.string.skip_back_feedback,
            Copy.Number(SKIP_SECONDS),
        )

    /** What a player page's picture area is, to a screen reader. */
    fun playerArea(kind: PlayerKind): Copy =
        if (kind == PlayerKind.Video) line(Res.string.player_video) else line(Res.string.player_audio)

    /** The picture's screen-reader action: what activating it does to the controls. */
    fun controlsAction(shown: Boolean): Copy =
        if (shown) line(Res.string.hide_controls) else line(Res.string.show_controls)

    /** The screen-reader actions that skip, as its actions menu lists them. */
    fun skipAction(forward: Boolean): Copy =
        counted(
            if (forward) Res.plurals.skip_forward_action else Res.plurals.skip_back_action,
            SKIP_SECONDS.toInt(),
        )

    /** A brightness or volume level as a slide shows it: "60%". */
    fun levelFeedback(level: Float): Copy = line(Res.string.level, Copy.Number((level * HUNDRED).roundToInt().toLong()))

    /** The bar's title: the item's name, or the grid's own words for one that will not open. */
    fun title(meta: GalleryItemMeta): Copy = meta.label()

    /** "12 of 340" — counted from one, the way a person counts. */
    fun position(
        index: Int,
        count: Int,
    ): Copy = line(Res.string.position, number(index + 1), number(count))

    class DetailRow(
        val label: Copy,
        val value: Copy,
    )

    /**
     * The Details sheet, in order. The plaintext columns (size, when added) are always known; the name,
     * the type and the album's name come from sealed blobs and read as unverifiable when they will not
     * open, in the same words the grid uses.
     *
     * "Size" is the size the user handed over, not what the vault occupies — the container adds a
     * header and a tag per chunk — so the row is never labelled as space or storage. "Added" is the
     * gallery's coarse age on purpose: the exact moment a file entered the vault is not something the
     * screen needs to show.
     */
    fun details(
        item: GalleryItem,
        album: AlbumTileName?,
        now: Long,
    ): List<DetailRow> {
        val type =
            when (val meta = item.meta) {
                is GalleryItemMeta.Readable -> typeName(meta.mime)
                GalleryItemMeta.Unreadable -> meta.label()
            }
        return listOf(
            DetailRow(line(Res.string.detail_name), item.meta.label()),
            DetailRow(line(Res.string.detail_type), type),
            DetailRow(line(Res.string.detail_size), GalleryFormat.size(item.size)),
            DetailRow(line(Res.string.detail_added), GalleryFormat.age(item.createdAt, now)),
            DetailRow(line(Res.string.detail_album), album?.label() ?: line(Res.string.not_in_an_album)),
        )
    }

    /** "Delete this file?" for exactly one; for more, the count. */
    fun deleteQuestion(count: Int): Copy =
        if (count == 1) {
            line(Res.string.delete_this_file_question)
        } else {
            counted(Res.plurals.delete_files_question, count)
        }

    /** The confirming button says the scale, as "Delete N originals" does on the import summary. */
    fun deleteAction(count: Int): Copy =
        if (count == 1) line(Res.string.delete) else counted(Res.plurals.delete_count, count)

    /**
     * Permanent, and why. Deleting removes the item's row, and its key with it, so the app can never
     * decrypt the file again — that is what the code guarantees, and all this says. It does not say
     * the bytes are erased or that nobody could ever recover anything: flash storage can keep old
     * blocks, and `docs/THREAT_MODEL.md` says so (hard rule 6).
     */
    fun deleteExplanation(count: Int): Copy =
        if (count == 1) line(Res.string.delete_explanation_one_file) else line(Res.string.delete_explanation_files)

    fun deleted(count: Long): Copy =
        if (count == 0L) {
            line(Res.string.nothing_deleted)
        } else {
            Copy.Plural(Res.plurals.files_deleted, count.toInt(), listOf(Copy.Number(count)))
        }

    /** The catalog deletes all or nothing, so this is true; why it failed is not known, so no why. */
    fun deleteFailed(): Copy = line(Res.string.delete_failed)

    /** What the viewer says after a delete from it — always one file — or a link no app took. */
    fun notice(notice: ViewerNotice): Copy =
        when (notice) {
            ViewerNotice.Deleted -> deleted(1)
            ViewerNotice.DeleteFailed -> deleteFailed()
            ViewerNotice.LinkNotOpened -> linkNotOpened()
        }

    /** The mark drawn above a page's message: the grid's type badge, or its mark for what failed a check. */
    fun pageBadge(
        page: ViewerPage,
        meta: GalleryItemMeta,
    ): Copy =
        when {
            page is ViewerPage.NotViewable -> page.badge
            page == ViewerPage.Unverified || page == ViewerPage.StoppedUnverified -> GalleryFormat.damagedMark()
            meta is GalleryItemMeta.Readable -> GalleryFormat.typeBadge(meta)
            else -> GalleryFormat.damagedMark()
        }

    /** A PDF's page, counted from 1: the indicator's words and each page's spoken name. */
    fun pdfPage(
        index: Int,
        count: Int,
    ): Copy = line(Res.string.pdf_page, number(index + 1), number(count))

    /**
     * A page's spoken name, and — for a page that would not draw — that it was not shown, in one
     * sentence a translator can reorder. Names no cause.
     */
    fun pdfPageSpoken(
        index: Int,
        count: Int,
        failed: Boolean,
    ): Copy =
        if (failed) {
            line(Res.string.pdf_page_not_shown_spoken, number(index + 1), number(count))
        } else {
            pdfPage(index, count)
        }

    /**
     * The page indicator's place in the bottom bar for [page], or `null` for no place — anything but a
     * PDF, where Details and Delete share the bar. Every PDF has the place, so Details and Delete sit in
     * the same spot on all of them, open or not:
     *
     * - Open, it names [reading], the page most on screen, and a tap jumps.
     * - Reading, the place is held empty for the first [PDF_DASHES_AFTER_MS] of [loadingMs] — a small
     *   PDF opens, and a locked one is refused, before dashes would show, so nothing flashes — then
     *   shows dashes, with no numbers and no jump.
     * - Refused, before its read or after it, the place stays empty; the page says why.
     *
     * At a large font it wraps, and only as "Page N" over "of M": the resource's other spaces do not
     * break. What a screen reader hears has plain spaces.
     */
    fun pdfIndicator(
        page: ViewerPage,
        meta: GalleryItemMeta,
        reading: Int,
        loadingMs: Long,
    ): IndicatorSlot? =
        when {
            !isPdf(meta) -> {
                null
            }

            page is ViewerPage.Pdf -> {
                IndicatorSlot.Shown(
                    PageIndicator(
                        text = line(Res.string.pdf_indicator, number(reading + 1), number(page.pageCount)),
                        spoken = line(Res.string.pdf_indicator_spoken, pdfPage(reading, page.pageCount)),
                        ready = true,
                    ),
                )
            }

            page != ViewerPage.Loading -> {
                IndicatorSlot.Held
            }

            loadingMs < PDF_DASHES_AFTER_MS -> {
                IndicatorSlot.Held
            }

            else -> {
                IndicatorSlot.Shown(
                    PageIndicator(
                        line(Res.string.pdf_indicator_loading),
                        line(Res.string.pdf_pages_loading),
                        ready = false,
                    ),
                )
            }
        }

    /** How long a PDF reads before its indicator shows dashes; a quicker one goes straight to its pages. */
    const val PDF_DASHES_AFTER_MS = 300L

    /** Beside the fast-scroll thumb while it is dragged: the page the drag has reached, counted from 1. */
    fun fastScrollPage(index: Int): Copy = line(Res.string.fast_scroll_page, number(index + 1))

    /** Beside a text file's fast-scroll thumb while it is dragged: the line the drag has reached, counted from 1. */
    fun fastScrollLine(index: Int): Copy = line(Res.string.fast_scroll_line, number(index + 1))

    /**
     * The Formatted / Plain switch: its words name the view shown ([formatted] or as written), as the
     * page indicator names the page shown; a screen reader hears what a tap does as its action.
     */
    fun textViewName(formatted: Boolean): Copy =
        if (formatted) line(Res.string.text_view_formatted) else line(Res.string.text_view_plain)

    fun textViewAction(formatted: Boolean): Copy =
        if (formatted) line(Res.string.show_as_written) else line(Res.string.show_formatted)

    /**
     * Above a Markdown or JSON file shown only as written. Each says why there is no formatted view and
     * nothing about the file's state: it was read and verified, and the limit is this viewer's.
     */
    fun formatNote(note: FormatNote): Copy =
        when (note) {
            FormatNote.TooLarge -> line(Res.string.format_note_too_large)
            FormatNote.TooComplex -> line(Res.string.format_note_too_complex)
            FormatNote.NotJson -> line(Res.string.format_note_not_json)
        }

    /** What a screen reader says for a task list item's box: drawn as a mark, never a control. */
    fun taskSpoken(done: Boolean): Copy = if (done) line(Res.string.task_done) else line(Res.string.task_not_done)

    /**
     * An image in a Markdown file, which is never fetched: its description where the image would be, in
     * brackets so it does not read as the file's own words; an image with no description still shows
     * its place. The description is the file's own words, passed through as written.
     */
    fun imageText(description: String): Copy =
        if (description.isBlank()) {
            line(Res.string.image_bare)
        } else {
            line(Res.string.image_described, Copy.Verbatim(description))
        }

    /** The jump-to-page dialog's title, and its confirm button. */
    fun jumpTitle(): Copy = line(Res.string.jump_title)

    fun jumpGo(): Copy = line(Res.string.jump_go)

    /** The jump field's label: which numbers it takes. */
    fun jumpFieldLabel(count: Int): Copy = line(Res.string.jump_field_label, number(1), number(count))

    /**
     * Why a jump did not go, shown in the dialog — `null` when it goes. A number no page has is said
     * to be out of the document's range, never moved to the nearest page.
     */
    fun jumpProblem(
        jump: PageJump,
        count: Int,
    ): Copy? =
        when (jump) {
            is PageJump.Go -> null
            PageJump.Empty -> line(Res.string.jump_empty)
            PageJump.NotANumber -> line(Res.string.jump_not_a_number)
            PageJump.OutOfRange -> line(Res.string.jump_out_of_range, number(1), number(count))
        }

    /** In place of one page of a PDF that would not draw; the others still show. Names no cause. */
    fun pdfPageNotShown(): Copy = line(Res.string.pdf_page_not_shown)

    fun cancel(): Copy = line(Res.string.cancel)

    /*
     * The confirmation before a web link leaves the vault. It shows the address exactly as the file
     * gives it — never the link's words, which can say anything — and the site it reaches on a line of
     * its own, since a user part (`google.com@…`) can make an address read as another. Every line is
     * true on the failure path: the browser and the site are not ours, so they "may" and "can"; the
     * vault locks only once the browser has taken the address.
     */

    fun linkTitle(): Copy = line(Res.string.link_title)

    fun linkSite(host: String): Copy = line(Res.string.link_site, Copy.Verbatim(host))

    fun linkLeaves(): Copy = line(Res.string.link_leaves)

    fun linkLocks(): Copy = line(Res.string.link_locks)

    fun linkOpen(): Copy = line(Res.string.link_open)

    /**
     * No app took the address: nothing left the vault and nothing locked. Why is not known — no app
     * for web links, or the platform refusing this address — so it names only what happened.
     */
    fun linkNotOpened(): Copy = line(Res.string.link_not_opened)

    /** The confirm button once pressed: the only thing saying why the buttons stopped responding. */
    fun deleting(): Copy = line(Res.string.deleting)

    fun back(): Copy = line(Res.string.back)

    fun detailsAction(): Copy = line(Res.string.details)

    // A family and a format: "image/jpeg" → "Image · JPEG". A type that says nothing more specific
    // than "some bytes" is called a file and left there, rather than dressed up as a format. The format's
    // name is the type's own, passed through; the family is a word of ours.
    private fun typeName(mime: String): Copy {
        if (mime == "application/pdf") return line(Res.string.type_pdf)
        val family =
            when (mime.substringBefore('/')) {
                "image" -> line(Res.string.type_image)
                "video" -> line(Res.string.type_video)
                "audio" -> line(Res.string.type_audio)
                "text" -> line(Res.string.type_text)
                else -> line(Res.string.type_file)
            }
        val format = mime.substringAfter('/', missingDelimiterValue = "").substringBefore(';').trim()
        return if (format.isEmpty() || format == "octet-stream") {
            family
        } else {
            line(Res.string.type_with_format, family, Copy.Verbatim(format.uppercase()))
        }
    }

    /** Only a failed integrity check takes the warning style (DESIGN: danger is for integrity failures). */
    fun pageIsWarning(page: ViewerPage): Boolean = page == ViewerPage.Unverified || page == ViewerPage.StoppedUnverified

    private fun line(
        resource: StringResource,
        vararg args: Copy,
    ): Copy = Copy.Text(resource, args.toList())

    /** A plural whose only argument is its own count, printed. */
    private fun counted(
        resource: PluralStringResource,
        count: Int,
    ): Copy = Copy.Plural(resource, count, listOf(number(count)))

    private fun number(value: Int): Copy = Copy.Number(value.toLong())

    private val SKIP_SECONDS = PlaybackRules.SKIP_MS / 1_000L
    private const val HUNDRED = 100
    private const val TEN = 10
}

/** The PDF page indicator: what it shows, what a screen reader says, and whether it is ready to jump. */
internal data class PageIndicator(
    val text: Copy,
    val spoken: Copy,
    val ready: Boolean,
)

/** The indicator's place in the bottom bar: kept empty, or showing an indicator. */
internal sealed interface IndicatorSlot {
    /** The place is kept, with nothing in it and nothing a screen reader lands on: Details and Delete stay put. */
    data object Held : IndicatorSlot

    data class Shown(
        val indicator: PageIndicator,
    ) : IndicatorSlot
}
