package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.Copy
import dev.ehsanfahad.darkchamber.feature.vault.api.AlbumDraftProblem
import dev.ehsanfahad.darkchamber.feature.vault.api.FilingDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryError
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItemMeta
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryOrder
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryScope
import dev.ehsanfahad.darkchamber.feature.vault.api.ImportStage
import dev.ehsanfahad.darkchamber.feature.vault.resources.Res
import dev.ehsanfahad.darkchamber.feature.vault.resources.add_files
import dev.ehsanfahad.darkchamber.feature.vault.resources.add_photos
import dev.ehsanfahad.darkchamber.feature.vault.resources.age_days
import dev.ehsanfahad.darkchamber.feature.vault.resources.age_hours
import dev.ehsanfahad.darkchamber.feature.vault.resources.age_just_now
import dev.ehsanfahad.darkchamber.feature.vault.resources.age_minutes
import dev.ehsanfahad.darkchamber.feature.vault.resources.age_weeks
import dev.ehsanfahad.darkchamber.feature.vault.resources.age_years
import dev.ehsanfahad.darkchamber.feature.vault.resources.album
import dev.ehsanfahad.darkchamber.feature.vault.resources.album_actions
import dev.ehsanfahad.darkchamber.feature.vault.resources.album_create_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.album_empty
import dev.ehsanfahad.darkchamber.feature.vault.resources.album_gone
import dev.ehsanfahad.darkchamber.feature.vault.resources.album_items
import dev.ehsanfahad.darkchamber.feature.vault.resources.album_name_label
import dev.ehsanfahad.darkchamber.feature.vault.resources.album_name_missing
import dev.ehsanfahad.darkchamber.feature.vault.resources.album_rename_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.albums_listing_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.back
import dev.ehsanfahad.darkchamber.feature.vault.resources.back_to_albums
import dev.ehsanfahad.darkchamber.feature.vault.resources.badge_audio
import dev.ehsanfahad.darkchamber.feature.vault.resources.badge_file
import dev.ehsanfahad.darkchamber.feature.vault.resources.badge_image
import dev.ehsanfahad.darkchamber.feature.vault.resources.badge_pdf
import dev.ehsanfahad.darkchamber.feature.vault.resources.badge_text
import dev.ehsanfahad.darkchamber.feature.vault.resources.badge_video
import dev.ehsanfahad.darkchamber.feature.vault.resources.cancel
import dev.ehsanfahad.darkchamber.feature.vault.resources.chooser_empty
import dev.ehsanfahad.darkchamber.feature.vault.resources.chooser_explanation_items
import dev.ehsanfahad.darkchamber.feature.vault.resources.chooser_explanation_one_item
import dev.ehsanfahad.darkchamber.feature.vault.resources.clear_search
import dev.ehsanfahad.darkchamber.feature.vault.resources.create
import dev.ehsanfahad.darkchamber.feature.vault.resources.create_and_move
import dev.ehsanfahad.darkchamber.feature.vault.resources.creating
import dev.ehsanfahad.darkchamber.feature.vault.resources.damaged_mark
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_album_explanation_empty
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_album_explanation_items
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_album_explanation_one_item
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_album_explanation_unknown
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_album_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_album_question
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_original
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_original_question
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_originals
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_originals_disclosure_files
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_originals_disclosure_one_file
import dev.ehsanfahad.darkchamber.feature.vault.resources.delete_originals_question
import dev.ehsanfahad.darkchamber.feature.vault.resources.deleting
import dev.ehsanfahad.darkchamber.feature.vault.resources.dismiss
import dev.ehsanfahad.darkchamber.feature.vault.resources.done
import dev.ehsanfahad.darkchamber.feature.vault.resources.empty_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.empty_unfiled
import dev.ehsanfahad.darkchamber.feature.vault.resources.empty_vault
import dev.ehsanfahad.darkchamber.feature.vault.resources.files_added
import dev.ehsanfahad.darkchamber.feature.vault.resources.files_not_added
import dev.ehsanfahad.darkchamber.feature.vault.resources.filing_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.getting_ready
import dev.ehsanfahad.darkchamber.feature.vault.resources.hidden_unreadable
import dev.ehsanfahad.darkchamber.feature.vault.resources.import_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.import_offer_filtered
import dev.ehsanfahad.darkchamber.feature.vault.resources.import_offer_not_newest_first
import dev.ehsanfahad.darkchamber.feature.vault.resources.importing
import dev.ehsanfahad.darkchamber.feature.vault.resources.in_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.keep_it
import dev.ehsanfahad.darkchamber.feature.vault.resources.keep_open
import dev.ehsanfahad.darkchamber.feature.vault.resources.keep_open_downloading
import dev.ehsanfahad.darkchamber.feature.vault.resources.keep_them
import dev.ehsanfahad.darkchamber.feature.vault.resources.listing_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.listing_unreadable
import dev.ehsanfahad.darkchamber.feature.vault.resources.move_to_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.moved_into_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.moved_into_album_none
import dev.ehsanfahad.darkchamber.feature.vault.resources.moved_into_album_partial
import dev.ehsanfahad.darkchamber.feature.vault.resources.moving
import dev.ehsanfahad.darkchamber.feature.vault.resources.new_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.no_albums
import dev.ehsanfahad.darkchamber.feature.vault.resources.no_originals_deleted
import dev.ehsanfahad.darkchamber.feature.vault.resources.none_selected
import dev.ehsanfahad.darkchamber.feature.vault.resources.not_in_an_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.nothing_added
import dev.ehsanfahad.darkchamber.feature.vault.resources.ok
import dev.ehsanfahad.darkchamber.feature.vault.resources.open_camera
import dev.ehsanfahad.darkchamber.feature.vault.resources.opening_vault
import dev.ehsanfahad.darkchamber.feature.vault.resources.order_control_description
import dev.ehsanfahad.darkchamber.feature.vault.resources.order_name_asc
import dev.ehsanfahad.darkchamber.feature.vault.resources.order_name_desc
import dev.ehsanfahad.darkchamber.feature.vault.resources.order_newest
import dev.ehsanfahad.darkchamber.feature.vault.resources.order_oldest
import dev.ehsanfahad.darkchamber.feature.vault.resources.originals_deleted
import dev.ehsanfahad.darkchamber.feature.vault.resources.originals_deleted_partial
import dev.ehsanfahad.darkchamber.feature.vault.resources.picker_failed
import dev.ehsanfahad.darkchamber.feature.vault.resources.reading_albums
import dev.ehsanfahad.darkchamber.feature.vault.resources.rename
import dev.ehsanfahad.darkchamber.feature.vault.resources.rename_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.renaming
import dev.ehsanfahad.darkchamber.feature.vault.resources.search_names
import dev.ehsanfahad.darkchamber.feature.vault.resources.search_no_match
import dev.ehsanfahad.darkchamber.feature.vault.resources.select_all
import dev.ehsanfahad.darkchamber.feature.vault.resources.selected
import dev.ehsanfahad.darkchamber.feature.vault.resources.show_newest_first
import dev.ehsanfahad.darkchamber.feature.vault.resources.size_bytes
import dev.ehsanfahad.darkchamber.feature.vault.resources.size_gib
import dev.ehsanfahad.darkchamber.feature.vault.resources.size_kib
import dev.ehsanfahad.darkchamber.feature.vault.resources.size_mib
import dev.ehsanfahad.darkchamber.feature.vault.resources.size_tib
import dev.ehsanfahad.darkchamber.feature.vault.resources.stage_copying
import dev.ehsanfahad.darkchamber.feature.vault.resources.stage_fetching
import dev.ehsanfahad.darkchamber.feature.vault.resources.stage_finishing
import dev.ehsanfahad.darkchamber.feature.vault.resources.stop
import dev.ehsanfahad.darkchamber.feature.vault.resources.stopping
import dev.ehsanfahad.darkchamber.feature.vault.resources.stopping_notice
import dev.ehsanfahad.darkchamber.feature.vault.resources.stopping_notice_downloading
import dev.ehsanfahad.darkchamber.feature.vault.resources.taken_out_of_album
import dev.ehsanfahad.darkchamber.feature.vault.resources.taken_out_of_album_none
import dev.ehsanfahad.darkchamber.feature.vault.resources.taken_out_of_album_partial
import dev.ehsanfahad.darkchamber.feature.vault.resources.tile_details
import dev.ehsanfahad.darkchamber.feature.vault.resources.unfile_selection
import dev.ehsanfahad.darkchamber.feature.vault.resources.unfiled
import dev.ehsanfahad.darkchamber.feature.vault.resources.unverified_preview
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource

/**
 * The gallery's and the album grid's lines, in one place a test can read: each function decides
 * which line a state calls for and returns it as [Copy]; the words are in this module's
 * `strings.xml`, and the screens resolve them. A UI test finds a label through the same call the
 * screen makes, never a retyped word.
 *
 * A sentence that names exactly one item ("this file"), or says something of its own for zero, is a
 * separate line chosen here; a plural resource is used only where the number is printed, because a
 * plural's "one" form is not "exactly one" in every language.
 *
 * Numbers are passed as [Copy.Number] and [Copy.Tenths], so their digits come from one place; the
 * units and the age words are lines of their own, for a translator to change.
 */
internal object GalleryFormat {
    /**
     * A short type badge for the media slot, standing in for the thumbnail until thumbnails exist.
     * Derived from the MIME family, so an unknown type still gets something honest rather than a
     * guess at the content. "TXT" is exactly what the viewer reads as text ([textKind]) — the stored
     * type or a known extension in the name — so a tile never promises a page its viewer won't show.
     */
    fun typeBadge(meta: GalleryItemMeta.Readable): Copy {
        val mime = meta.mime
        return when {
            mime.startsWith("image/") -> line(Res.string.badge_image)
            mime.startsWith("video/") -> line(Res.string.badge_video)
            mime.startsWith("audio/") -> line(Res.string.badge_audio)
            mime == "application/pdf" -> line(Res.string.badge_pdf)
            textKind(meta) != null -> line(Res.string.badge_text)
            else -> line(Res.string.badge_file)
        }
    }

    /**
     * What the order control reads as, collapsed.
     *
     * The control names the **current** order rather than the action, which is what stops the grid's
     * order being invisible until someone goes looking for it.
     *
     * The two name labels are the Latin alphabet's, matching every file manager a user has met. They
     * are also the limit of what the ordering actually is — a case fold and a code-point comparison,
     * not locale collation — so a vault named in another script is ordered consistently but not the
     * way that script would order it. The label and the comparison are owed the same localization
     * pass, and neither should be presented as having had it.
     */
    fun orderLabel(order: GalleryOrder): Copy =
        // Exhaustive on purpose: a fifth order must be made to name itself rather than inheriting
        // whichever branch happened to be last.
        when (order) {
            GalleryOrder.Newest -> line(Res.string.order_newest)
            GalleryOrder.Oldest -> line(Res.string.order_oldest)
            GalleryOrder.NameAsc -> line(Res.string.order_name_asc)
            GalleryOrder.NameDesc -> line(Res.string.order_name_desc)
        }

    /**
     * The search field's label, which is also what the affordance that opens it says.
     *
     * "Search names", not "Search": only the name is matched. The MIME type sits in the same
     * decrypted metadata and is deliberately not searched, and date, size and kind are sort keys
     * rather than queries — so a bare "Search" would invite "pdf", or a date, and return nothing
     * with no way to tell that from an empty vault.
     */
    fun searchNames(): Copy = line(Res.string.search_names)

    /**
     * What the collapsed order control is **called**, as opposed to what it reads.
     *
     * The control shows the order and a caret, which is right on screen and useless spoken: "Newest"
     * announced on its own does not say it is a control, what it controls, or that a list of other
     * orders is behind it. Every aperture element already carries a description for the same reason
     * (docs/DESIGN.md §13) — a drawing that cannot be read aloud needs words somewhere.
     */
    fun orderControlDescription(order: GalleryOrder): Copy =
        line(Res.string.order_control_description, orderLabel(order))

    /**
     * The way out of the search field.
     *
     * "Clear search", not "Done": closing **discards the query**, so a label implying the filter is
     * kept would hide the one consequence of pressing it. Closing and clearing are one action because
     * a filter that outlives its field has nothing on screen to explain or undo it.
     */
    fun clearSearch(): Copy = line(Res.string.clear_search)

    /**
     * What the album mark on a tile is **called**, for a reader rather than an eye.
     *
     * The badge draws a mark and the album's name. Seen together those say "this is in an album
     * called Trip"; announced, the name alone is a stray word between a file name and a size — so
     * the mark carries the relationship and the name stays the name.
     *
     * Unlike the album grid's badge, where the word "Album" is already beside the mark and a reader
     * announcing both would say it twice.
     */
    fun inAlbum(): Copy = line(Res.string.in_album)

    /**
     * Why a just-finished import may not be where the user is looking.
     *
     * **Says "may", and never a number.** A finished batch carries counts and no ids, so this layer
     * cannot know whether a filter is hiding one of the new items, all of them or none — and a
     * sentence like "2 new items are hidden" would be inventing the one fact nobody has. Both lines
     * describe the *screen*, which is knowable, and leave the user to look.
     *
     * The two cases are genuinely different and must not share a sentence: a query can leave an item
     * off the grid entirely, while an order only moves it.
     */
    fun importOfferExplanation(offer: ImportOffer): Copy =
        when (offer) {
            ImportOffer.ClearSearch -> line(Res.string.import_offer_filtered)
            ImportOffer.ShowNewestFirst -> line(Res.string.import_offer_not_newest_first)
        }

    /** What the offer's one action says. Each names where it leads rather than agreeing with it. */
    fun importOfferAction(offer: ImportOffer): Copy =
        when (offer) {
            // The same words the search control uses for the same act, because it *is* the same act
            // — a second phrasing would read as a second, different thing.
            ImportOffer.ClearSearch -> clearSearch()

            ImportOffer.ShowNewestFirst -> line(Res.string.show_newest_first)
        }

    /**
     * What a search had to leave out, or `null` when it left out nothing.
     *
     * An item whose metadata will not open has no name to match, so a query cannot include it — and
     * the exclusion is **stated**, because a search that silently dropped those rows would be a way
     * to make tampering invisible (docs/THREAT_MODEL.md). The item is still listed everywhere else;
     * this is about results only.
     *
     * It does not say why. A GCM tag mismatch is all that is known, and corruption and tampering are
     * indistinguishable from here, so naming either would be a guess presented as a finding (hard
     * rule #6).
     *
     * Null rather than an empty line, like [noAlbums]: the absence is then testable, and the caller
     * is not left deciding whether a blank line should take up space.
     */
    fun hiddenUnreadable(count: Int): Copy? = if (count == 0) null else counted(Res.plurals.hidden_unreadable, count)

    /**
     * What to say when a listing has nothing in it. **Three situations, three answers**, because an
     * empty grid is not one state:
     *
     * - A vault with no files is a new vault, and what it needs is to be told how to put something in.
     * - An album with nothing in it is a perfectly ordinary album; the user filed nothing here yet,
     *   and the way things get filed is from the item grid, so that is what it says.
     * - Nothing unfiled means everything *has* been filed, which is a success rather than an absence
     *   and should not read as one.
     *
     * Saying the first of these on an empty album would tell a user with five hundred files that
     * their vault is empty.
     *
     * **And a fourth situation that is none of those: [unreadable], the listing could not be read.**
     * The grid is equally empty then, but all three answers above assert something about what is in
     * the vault, which is the one thing a failed read cannot know — "Nothing in the vault yet" after
     * the index failed to open says the files are gone. The failed answer describes the read instead,
     * is the same whatever the scope, and claims no absence. It is a parameter rather than the caller's
     * choice of line so that the decision sits here, where it can be tested, instead of in a
     * composable nothing can assert on.
     *
     * **And a fifth: [searching], the grid is empty because nothing matched.** All three ordinary
     * answers would be false — a search for "tax" inside a full album must not report the album as
     * empty — so this one talks about the query instead, and is the same whatever the scope for the
     * same reason the failed read is. It also says what a query is matched *against*, because the two
     * ways to get no results that are not a typing mistake are invisible otherwise: names only, and
     * this screen only.
     *
     * **[unreadable] outranks it**, and only in that direction. The query is still in the field when a
     * read fails, so both are true at once, and "nothing matches" would blame someone's typing for a
     * vault that did not open.
     */
    fun emptyListing(
        scope: GalleryScope,
        unreadable: Boolean,
        searching: Boolean = false,
    ): Copy =
        if (unreadable) {
            line(Res.string.listing_unreadable)
        } else if (searching) {
            line(Res.string.search_no_match)
        } else {
            // Exhaustive on purpose: a fourth scope must be made to answer for itself rather than
            // inheriting whichever branch happened to be last.
            when (scope) {
                GalleryScope.WholeVault -> line(Res.string.empty_vault)
                GalleryScope.Album -> line(Res.string.empty_album)
                GalleryScope.Unfiled -> line(Res.string.empty_unfiled)
            }
        }

    /**
     * What to say when there are no albums, or `null` to say nothing at all.
     *
     * Says what an album is *for*, because a blank grid teaches nothing — and only that, since the
     * create affordance is on the same screen and does not need describing in prose. And it
     * says what an album is **not**: grouping, not protection. Everything in the vault is already
     * encrypted, and a user who reads "album" as "extra lock" has been misled by omission — the one
     * place this screen could overstate what the app does (hard rule #6).
     *
     * **When the listing could not be read there is nothing honest to put here**, hence the null. "No
     * albums yet" would be an absence nobody established. Unlike the item grid, which needs *some*
     * message because the empty listing is the whole of it, that screen still has the banner saying
     * the read failed and the Unfiled entry leading somewhere true — a second line would be the
     * banner's sentence twice.
     */
    fun noAlbums(unreadable: Boolean): Copy? = if (unreadable) null else line(Res.string.no_albums)

    /**
     * What the create affordance and its dialog say.
     *
     * "New album" in both places, deliberately the same words: a button and the dialog it opens that
     * disagree about what is happening make the user check which one they are in.
     */
    fun newAlbum(): Copy = line(Res.string.new_album)

    /** The field's label. Says what is being named, since the dialog's title is the only other clue. */
    fun albumNameLabel(): Copy = line(Res.string.album_name_label)

    /**
     * Why a draft is not an album yet, said next to the field rather than as a banner.
     *
     * Both lines say what the state of the world is, because that is the question someone staring at
     * a dialog that did not close actually has:
     *
     * - A missing name is not a failure and must not read as one — nothing was attempted, and the fix
     *   is one word in the field above.
     * - A refused create says **nothing was created**, which is true: the vault seals the name before
     *   it writes the row, so a create that fails leaves no half-made album behind. Saying so is what
     *   stops the user hunting the grid for something that might be there (hard rule 6).
     */
    fun albumDraftProblem(problem: AlbumDraftProblem): Copy =
        when (problem) {
            AlbumDraftProblem.NameMissing -> line(Res.string.album_name_missing)

            AlbumDraftProblem.CreateFailed -> line(Res.string.album_create_failed)

            // Not "nothing changed": what is true, and what the user needs, is that the album still
            // answers to the name it had.
            AlbumDraftProblem.RenameFailed -> line(Res.string.album_rename_failed)
        }

    /**
     * The selection bar's filing action, and the chooser's heading.
     *
     * **"Move to album", never "Add to album".** An item belongs to at most one album, so filing
     * something already filed takes it out of where it was — and a user who read "add" and believes
     * they now hold a second encrypted copy has been misled about what the vault contains (hard rule
     * #6). "Move" is the same length and the truth.
     */
    fun moveToAlbum(): Copy = line(Res.string.move_to_album)

    /**
     * Taking items out of an album.
     *
     * Worded so it **cannot** be read as deletion, which is the risk: this button sits where a shred
     * button will eventually sit, on a screen full of selected files. "Remove" is avoided for the same
     * reason — it is what every other app's delete button says. This names the state the items end up
     * in, which is the one the vault actually has.
     */
    fun unfileSelection(): Copy = line(Res.string.unfile_selection)

    /** The chooser's one-line explanation of what choosing does. "This item" for exactly one. */
    fun chooserExplanation(count: Int): Copy =
        if (count == 1) {
            line(Res.string.chooser_explanation_one_item)
        } else {
            counted(Res.plurals.chooser_explanation_items, count)
        }

    /** What the chooser says when there is nothing to choose, which is also when creating is the way on. */
    fun chooserEmpty(): Copy = line(Res.string.chooser_empty)

    /**
     * What came of a move — and when some of it did not happen, it says so.
     *
     * "4 of 5" rather than "4" or "5", following the import's deleted-originals line rather than
     * inventing a third style for the same shape of bad news. The first number alone loses that
     * anything was skipped; the second would tell someone five items are filed when four are.
     *
     * The skipped ones are items that left the vault between being selected and being moved, which is
     * why the reason is stated plainly instead of being guessed at.
     *
     * Each destination has whole sentences of its own, so a translator never fits one phrase into
     * every count. Taking items out says "the album", never "removed" or "deleted" — the items are in
     * the vault, outside any album — and never "their album" or "its album": there is exactly one
     * album to refer to, because taking items out is only offered from inside one.
     */
    fun movedCount(
        moved: Int,
        requested: Int,
        destination: FilingDestination,
    ): Copy {
        val lines =
            when (destination) {
                FilingDestination.Album -> MOVED_INTO_ALBUM
                FilingDestination.Unfiled -> TAKEN_OUT_OF_ALBUM
            }
        return when {
            moved == 0 -> line(lines.none)

            // The form follows the second number, the count the noun in the rest of the sentence
            // agrees with.
            moved < requested -> plural(lines.partial, requested, number(moved), number(requested))

            else -> counted(lines.all, moved)
        }
    }

    /** The rename dialog's heading, and the menu entry that opens it. */
    fun renameAlbum(): Copy = line(Res.string.rename_album)

    /** The other entry in that menu. */
    fun deleteAlbum(): Copy = line(Res.string.delete_album)

    /**
     * The spoken name of the control those two entries live behind.
     *
     * It names its **subject**, not its shape: three dots are nothing to a screen reader, and "more"
     * on its own does not say more of what. The album is not named here either — the bar above
     * already says which album the screen is, and repeating a decrypted name into a second
     * announcement buys nothing.
     */
    fun albumActions(): Copy = line(Res.string.album_actions)

    /**
     * The delete confirmation's heading and body — **the most load-bearing copy in the album
     * surface**.
     *
     * A user arriving here expects folder semantics: delete the folder, lose what is in it. The
     * opposite happens. An album is a label on an item, not a container that owns it, so deleting one
     * keeps every file and leaves them unfiled. Someone who assumed otherwise would either be
     * terrified of a harmless action or, worse, delete an album *in order* to delete its contents and
     * believe the files were gone.
     *
     * So the body states the outcome first and in plain words, and says where the items go — because
     * "kept" without "where" sends someone hunting an empty album grid for five hundred files.
     *
     * What it must never say (hard rule 6, and the honesty rules in docs/DESIGN.md):
     *
     * - that it frees space — it frees one small row and nothing else;
     * - that it deletes, removes or clears files — it does not touch a single one;
     * - that it is permanent or irreversible in any way that implies data loss. The album is gone for
     *   good; the files are not, and conflating the two is the misreading this dialog exists to stop.
     *
     * The empty case says so plainly rather than reciting the reassurance: there is nothing in it to
     * reassure anyone about, and copy that insists on safety where no risk exists reads as a warning.
     */
    fun deleteAlbumQuestion(): Copy = line(Res.string.delete_album_question)

    fun deleteAlbumExplanation(itemCount: Int?): Copy =
        when (itemCount) {
            // Not yet known, which is not the same as zero. The heading this dialog opens from appears
            // as soon as the album does, and that is independent of the item listing's first emission —
            // so "This album is empty" here would be a guess dressed as a fact, in the one dialog whose
            // job is to be exactly right about what is at stake. The rule holds at any size, so it is
            // stated without a number.
            null -> line(Res.string.delete_album_explanation_unknown)

            0 -> line(Res.string.delete_album_explanation_empty)

            1 -> line(Res.string.delete_album_explanation_one_item)

            else -> counted(Res.plurals.delete_album_explanation_items, itemCount)
        }

    /**
     * A delete that failed, said without the reassurance the create's failure can honestly give.
     *
     * The vault unfiles the items and then deletes the album row, with no transaction spanning the
     * two. So "nothing changed" **might be false**: interrupted between the writes, the items are
     * already unfiled and the album is still there, holding nothing. The copy says what the user can
     * then see with their own eyes, and tells them the one thing that is certainly still true — the
     * files are all still in the vault.
     */
    fun deleteAlbumFailed(): Copy = line(Res.string.delete_album_failed)

    /**
     * The album is not there any more — deleted from another screen while this one was open.
     *
     * Says where the items went, for the same reason the confirmation does: the grid in front of the
     * user has just emptied, and an empty grid with no explanation reads as files that are gone.
     */
    fun albumGone(): Copy = line(Res.string.album_gone)

    /** The one way out of that notice. Says where it leads rather than just "OK". */
    fun backToAlbums(): Copy = line(Res.string.back_to_albums)

    /**
     * What an album tile says under its name.
     *
     * A count and nothing more. **No wording that implies an album protects anything** — no "locked",
     * no "secured", no padlock to caption: an album organises, and a separate security boundary is
     * something this app does not have (hard rule #6). "Empty" rather than "0 items" for the same
     * reason the selection count avoids zero — a fresh album is the ordinary state of one just
     * created, and it should read as a fact rather than a fault.
     */
    fun albumSubtitle(itemCount: Int): Copy =
        if (itemCount == 0) line(Res.string.album_empty) else counted(Res.plurals.album_items, itemCount)

    /**
     * How many items are selected.
     *
     * Says "None selected" rather than "0 selected", because zero is a state the user can arrive at
     * without asking: an item selected a moment ago can leave the listing — shredded, or moved out
     * of the album being viewed — and the selection is intersected with what is on screen. The mode
     * stays, so the bar has to read sensibly with nothing in it.
     */
    fun selectedCount(count: Int): Copy =
        if (count == 0) line(Res.string.none_selected) else counted(Res.plurals.selected, count)

    /**
     * What to say about the stage an import is in, or **null** when there is nothing worth saying.
     *
     * Two of the four stages get no label. The encrypt is the ordinary case and the card's heading
     * already says which file of how many, so a line repeating it would appear on every import and
     * inform nobody. A null stage is presentation declining to name one yet, because it has not
     * lasted long enough to be worth a word.
     *
     * The wait is **not** called "Downloading". We cannot tell a download from a provider that is
     * merely slow, and naming the wrong one is the kind of small lie hard rule 6 exists to prevent —
     * while "waiting for the file" is true in either case and still explains the stall, which is the
     * whole reason the stage is surfaced at all.
     */
    fun stageLabel(stage: ImportStage?): Copy? =
        when (stage) {
            ImportStage.FETCHING -> line(Res.string.stage_fetching)
            ImportStage.COPYING -> line(Res.string.stage_copying)
            ImportStage.FINISHING -> line(Res.string.stage_finishing)
            ImportStage.ENCRYPTING, null -> null
        }

    /**
     * The load-bearing sentence of the import card. A lock or a background ends the batch, and
     * afterwards there is nobody left to tell — warning beforehand is the only chance there is, so
     * it stays visible for the whole import rather than only at the start.
     *
     * **During a fetch it admits what stopping does not stop.** The phone goes on downloading the
     * file regardless, because no API can call a provider's transfer back
     * (`docs/ARCHITECTURE.md`) — and on a metered connection that is the user's data being spent
     * after they believe they have stopped. This is the more important of the two places that is
     * said, because it is the only one a *lock* reaches: after a lock the state is gone and there is
     * nobody to tell.
     *
     * One sentence more, not a paragraph. The honest point is narrow, and over-explaining a small,
     * rare cost on a progress card would turn it into a warning about the app.
     */
    fun keepOpenNotice(stage: ImportStage?): Copy =
        if (downloading(stage)) line(Res.string.keep_open_downloading) else line(Res.string.keep_open)

    /**
     * Shown from the moment Stop is tapped until the batch actually ends.
     *
     * Says a stop *may take a moment* rather than naming what it is waiting for, because that
     * depends on where the stop lands. Waiting for a provider to hand the file over is abandoned at
     * once; part-way through the encrypt the stop takes effect on the next read of the payload,
     * which is kilobytes away but still not instant (`docs/ARCHITECTURE.md` — the stop predicate is
     * the same check a lock uses, and it lands on the next read of the payload). Promising an
     * instant stop would be the opposite error (hard rule 6), so it promises neither. The second
     * half is the part that stops the wait feeling like a loss.
     *
     * **And during a fetch it says the file is still coming**, for the same reason as above: the
     * batch has heard the user, and the transfer has not.
     */
    fun stoppingNotice(stage: ImportStage?): Copy =
        if (downloading(stage)) line(Res.string.stopping_notice_downloading) else line(Res.string.stopping_notice)

    /**
     * Whether a transfer is actually running, which picks the notices' longer sentences.
     *
     * [ImportStage.FETCHING] is the **only** stage where this is true, which is why the stage is
     * surfaced at all: a stop during the encrypt leaves no transfer running, a streaming provider's
     * transfer ends when the stream closes, and a batch with no stage yet has not reached a file.
     * Saying it at any of those would be a warning about a cost that is not being paid.
     */
    private fun downloading(stage: ImportStage?): Boolean = stage == ImportStage.FETCHING

    /** Binary units, one decimal above a kibibyte — the sizes a file manager would show. */
    fun size(bytes: Long): Copy {
        if (bytes < KIB) return line(Res.string.size_bytes, Copy.Number(bytes))
        // Up a unit while the value fills one; past the last unit, the last one counts on.
        var value = bytes.toDouble() / KIB
        var unit = 0
        while (value >= KIB && unit < UNITS.lastIndex) {
            value /= KIB
            unit++
        }
        return line(UNITS[unit], tenths(value))
    }

    /**
     * A coarse age. Deliberately imprecise: the exact second a file entered the vault is not
     * information a listing needs to broadcast, and coarse labels stay readable as a vault ages.
     * A [createdAt] in the future (a clock that moved backwards) reads as "just now" rather than a
     * negative age.
     */
    fun age(
        createdAt: Long,
        now: Long,
    ): Copy {
        val elapsed = (now - createdAt).coerceAtLeast(0L)
        return when {
            elapsed < MINUTE -> line(Res.string.age_just_now)
            elapsed < HOUR -> ago(Res.plurals.age_minutes, elapsed / MINUTE)
            elapsed < DAY -> ago(Res.plurals.age_hours, elapsed / HOUR)
            elapsed < WEEK -> ago(Res.plurals.age_days, elapsed / DAY)
            elapsed < YEAR -> ago(Res.plurals.age_weeks, elapsed / WEEK)
            else -> ago(Res.plurals.age_years, elapsed / YEAR)
        }
    }

    /** How long ago, in [resource]'s unit: a plural on the count, so a language can vary the unit's word. */
    private fun ago(
        resource: PluralStringResource,
        count: Long,
    ): Copy = Copy.Plural(resource, count.toInt(), listOf(Copy.Number(count)))

    /**
     * The control that ends something without changing anything: the import summary's dismissal, and
     * leaving selection mode.
     */
    fun done(): Copy = line(Res.string.done)

    /**
     * How a finished batch reads. "Nothing was added." for zero rather than a count, because a batch
     * where everything failed should not read like a success with an awkward number in it.
     */
    fun importedCount(imported: Int): Copy =
        if (imported == 0) line(Res.string.nothing_added) else counted(Res.plurals.files_added, imported)

    /**
     * How many did not make it in. Says only that — not why, and not that they were skipped "safely"
     * or anything else we cannot stand behind (hard rule #6).
     *
     * It used to say "couldn't be read", which named a cause. That was true while an unreadable source
     * was the only way a file could fail; now that an import can be filed into an album as it is
     * created, a destination that disappeared mid-batch fails the file too — and blaming the file for
     * that would send someone looking for corruption that is not there.
     */
    fun failedCount(failed: Int): Copy = counted(Res.plurals.files_not_added, failed)

    /** The action on the summary. Says how many, because "Delete originals" hides the scale. */
    fun deleteOriginals(count: Int): Copy =
        if (count == 1) line(Res.string.delete_original) else counted(Res.plurals.delete_originals, count)

    /** The heading of the dialog that action opens: the same scale, asked as a question. */
    fun deleteOriginalsQuestion(count: Int): Copy =
        if (count == 1) {
            line(Res.string.delete_original_question)
        } else {
            counted(Res.plurals.delete_originals_question, count)
        }

    /**
     * What came of the deletion — and when a provider refused some, it says so.
     *
     * "2 of 3" rather than "2" or "3": the first number alone loses that anything was refused, and
     * the second would tell someone a file is gone while it is still sitting in their Downloads.
     */
    fun deletedOriginals(
        deleted: Int,
        requested: Int,
    ): Copy =
        when {
            deleted == 0 -> {
                line(Res.string.no_originals_deleted)
            }

            // The form follows the second number, the count "originals" agrees with.
            deleted < requested -> {
                plural(Res.plurals.originals_deleted_partial, requested, number(deleted), number(requested))
            }

            else -> {
                counted(Res.plurals.originals_deleted, deleted)
            }
        }

    /**
     * The disclosure. Non-dismissable on screen, because this is the only place the limits of
     * deleting are stated — a dialog someone taps past has told them nothing.
     *
     * Every clause is doing work, and none of it is reassurance:
     *
     * - The vault's copy is encrypted, which is the question anyone has at this dialog: am I about
     *   to lose this?
     * - We **ask** the system. Deleting an original is `DocumentsContract.deleteDocument` on a
     *   provider that may say no — the app does not do the deleting and cannot promise the outcome.
     * - Wear-levelling. A flash controller writes where it likes and the filesystem never addresses
     *   the old blocks again; a deleted file's bytes can survive on the chip. Saying so is the same
     *   discipline DESIGN §11 imposes on the shredder — "reduces the chance of recovery", never
     *   "permanently erases" (`docs/THREAT_MODEL.md` out-of-scope item 3, hard rule #6).
     */
    fun deleteOriginalsDisclosure(count: Int): Copy =
        if (count == 1) {
            line(Res.string.delete_originals_disclosure_one_file)
        } else {
            counted(Res.plurals.delete_originals_disclosure_files, count)
        }

    /** The camera button's spoken name. It opens the camera; it does not take a photo. */
    fun openCamera(): Copy = line(Res.string.open_camera)

    /**
     * The spoken words for a preview whose bytes failed their integrity tag — where no name is read
     * out beside it to carry the meaning, as one is under a gallery tile. A failed tag cannot say
     * whether it was tampering or decay, and says nothing about the item's own bytes, so neither is
     * claimed (hard rule #6).
     */
    fun unverifiedPreview(): Copy = line(Res.string.unverified_preview)

    /**
     * What a tile's badge says to a screen reader, in place of its glyph; `null` to read the glyph.
     *
     * Only a preview that failed its check has words to add: its "!" would be read as "exclamation
     * mark", so it speaks [unverifiedPreview] instead, and the tile — which merges its children —
     * announces that beside the name. A type badge reads fine as itself. An item whose details will
     * not open is never asked for a preview, and its name already says what is wrong.
     */
    fun badgeSpoken(
        meta: GalleryItemMeta,
        previewUnverified: Boolean,
    ): Copy? = if (previewUnverified && meta is GalleryItemMeta.Readable) unverifiedPreview() else null

    /** While the vault's first listing is being read. */
    fun openingVault(): Copy = line(Res.string.opening_vault)

    /** The import card before the first file has started. */
    fun gettingReady(): Copy = line(Res.string.getting_ready)

    /** The rename dialog's confirm button, and what it says while the rename is being saved. */
    fun rename(): Copy = line(Res.string.rename)

    fun renaming(): Copy = line(Res.string.renaming)

    /** The create dialog's confirm button (album grid), and what it says while saving. */
    fun create(): Copy = line(Res.string.create)

    fun creating(): Copy = line(Res.string.creating)

    /** Closes the chooser without moving anything; [back] leaves its create view for the list. */
    fun cancel(): Copy = line(Res.string.cancel)

    fun back(): Copy = line(Res.string.back)

    /** The chooser's create view: its confirm button, and what the chooser says while moving. */
    fun createAndMove(): Copy = line(Res.string.create_and_move)

    fun moving(): Copy = line(Res.string.moving)

    /** Acknowledges a notice that offers nothing else. */
    fun ok(): Copy = line(Res.string.ok)

    /** A delete dialog's way out for one thing: the album stays, or the one original does. */
    fun keepIt(): Copy = line(Res.string.keep_it)

    /**
     * The originals delete dialog's way out: the originals stay. "It" for exactly one, a choice
     * between two lines rather than a plural, since the words name no count.
     */
    fun keepOriginals(count: Int): Copy = if (count == 1) keepIt() else line(Res.string.keep_them)

    /** A delete confirmation's action, and what it says once pressed. */
    fun delete(): Copy = line(Res.string.delete)

    fun deleting(): Copy = line(Res.string.deleting)

    /** The import actions: the file picker, and the photo picker. */
    fun addFiles(): Copy = line(Res.string.add_files)

    fun addPhotos(): Copy = line(Res.string.add_photos)

    /** Selects every item on screen. */
    fun selectAll(): Copy = line(Res.string.select_all)

    /** The import card's heading: which file of how many, counted from one. */
    fun importing(
        number: Int,
        total: Int,
    ): Copy = line(Res.string.importing, number(number), number(total))

    /**
     * The import card's stop button, and what it says once pressed. The button says what stopping
     * keeps, because the question at that moment is whether it throws the batch away.
     */
    fun stop(): Copy = line(Res.string.stop)

    fun stopping(): Copy = line(Res.string.stopping)

    /** The picker would not open at all: nothing was chosen, so nothing was added. */
    fun pickerFailed(): Copy = line(Res.string.picker_failed)

    /** A tile's second line: its size, then its age. */
    fun tileDetails(
        bytes: Long,
        createdAt: Long,
        now: Long,
    ): Copy = line(Res.string.tile_details, size(bytes), age(createdAt, now))

    /**
     * The gallery's error banner, for the errors this screen words itself. A failed delete is the
     * viewer's sentence, shared, so it is not here.
     */
    fun bannerError(error: GalleryError): Copy? =
        when (error) {
            GalleryError.ImportFailed -> line(Res.string.import_failed)

            GalleryError.ListingFailed -> line(Res.string.listing_failed)

            // Says where they are rather than only what failed: the user is looking at a selection
            // that did not move, and the one thing they need to know is that nothing was lost.
            GalleryError.FilingFailed -> line(Res.string.filing_failed)

            GalleryError.DeleteFailed -> null
        }

    /** Closes a banner. */
    fun dismiss(): Copy = line(Res.string.dismiss)

    /** While the album grid's first listing is being read. */
    fun readingAlbums(): Copy = line(Res.string.reading_albums)

    /** The album grid's banner when its listing failed; the banner closes on a tap, and says so. */
    fun albumsListingFailed(): Copy = line(Res.string.albums_listing_failed)

    /** The entry for items in no album: its title, the badge above it, and its subtitle. */
    fun unfiled(): Copy = line(Res.string.unfiled)

    fun notInAnAlbum(): Copy = line(Res.string.not_in_an_album)

    /** The badge over an album tile's name. */
    fun album(): Copy = line(Res.string.album)

    /**
     * The mark for something that failed its check: a tile's badge when its details or its preview
     * would not verify, and an album tile's empty cover when its name would not. Spoken words for it
     * are [unverifiedPreview]; on its own a reader says "exclamation mark".
     */
    fun damagedMark(): Copy = line(Res.string.damaged_mark)

    private fun line(
        resource: StringResource,
        vararg args: Copy,
    ): Copy = Copy.Text(resource, args.toList())

    private fun plural(
        resource: PluralStringResource,
        count: Int,
        vararg args: Copy,
    ): Copy = Copy.Plural(resource, count, args.toList())

    /** A plural whose only argument is its own count, printed. */
    private fun counted(
        resource: PluralStringResource,
        count: Int,
    ): Copy = plural(resource, count, number(count))

    private fun number(value: Int): Copy = Copy.Number(value.toLong())

    /** One destination's three reports of a move: none moved, all moved, some moved. */
    private class MoveLines(
        val none: StringResource,
        val all: PluralStringResource,
        val partial: PluralStringResource,
    )

    private val MOVED_INTO_ALBUM =
        MoveLines(Res.string.moved_into_album_none, Res.plurals.moved_into_album, Res.plurals.moved_into_album_partial)
    private val TAKEN_OUT_OF_ALBUM =
        MoveLines(
            Res.string.taken_out_of_album_none,
            Res.plurals.taken_out_of_album,
            Res.plurals.taken_out_of_album_partial,
        )

    /** [value] to one decimal, rounded down, as the number function writes tenths. */
    private fun tenths(value: Double): Copy = Copy.Tenths((value * TENTHS).toLong())

    private const val KIB = 1024
    private const val TENTHS = 10
    private val UNITS = listOf(Res.string.size_kib, Res.string.size_mib, Res.string.size_gib, Res.string.size_tib)

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR
    private const val WEEK = 7 * DAY
    private const val YEAR = 365 * DAY
}
