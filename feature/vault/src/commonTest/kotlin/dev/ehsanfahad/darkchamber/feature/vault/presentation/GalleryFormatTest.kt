package dev.ehsanfahad.darkchamber.feature.vault.presentation

import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import dev.ehsanfahad.darkchamber.feature.vault.api.AlbumDraftProblem
import dev.ehsanfahad.darkchamber.feature.vault.api.FilingDestination
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryError
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryItemMeta
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryOrder
import dev.ehsanfahad.darkchamber.feature.vault.api.GalleryScope
import dev.ehsanfahad.darkchamber.feature.vault.api.ImportStage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The gallery's and the album grid's words. Each line is written from the failure path, and the
 * claims it must never make are asserted absent, so a later rewrite cannot quietly bring one in.
 *
 * Every expectation is the English a user reads, resolved from the module's resources: a change to
 * the strings that changes what is read fails here.
 */
class GalleryFormatTest : ResourceTest() {
    private suspend fun badge(
        name: String,
        mime: String,
    ) = GalleryFormat.typeBadge(GalleryItemMeta.Readable(name, mime)).resolve()

    @Test
    fun type_badges_follow_the_mime_family() =
        runTest {
            assertEquals("IMG", badge("a", "image/heic"))
            assertEquals("VID", badge("a", "video/mp4"))
            assertEquals("AUD", badge("a", "audio/mpeg"))
            assertEquals("PDF", badge("a", "application/pdf"))
            assertEquals("TXT", badge("a", "text/markdown"))
        }

    /** An unknown type gets an honest label, not a guess at what the file might be. */
    @Test
    fun an_unknown_mime_falls_back_to_a_neutral_badge() =
        runTest {
            assertEquals("FILE", badge("a", "application/x-sqlite3"))
            assertEquals("FILE", badge("a", ""))
            assertEquals("FILE", badge("archive.zip", "application/octet-stream"))
        }

    /** The grid calls "TXT" exactly what the viewer reads as text, so a tile never contradicts its page. */
    @Test
    fun the_text_badge_follows_the_viewers_text_rule() =
        runTest {
            assertEquals("TXT", badge("notes.md", "application/octet-stream"))
            assertEquals("TXT", badge("data.json", "application/octet-stream"))
            assertEquals("TXT", badge("data", "application/json"))
            assertEquals("TXT", badge("feed", "application/xml"))
            assertEquals("TXT", badge("page.HTML", ""))
            assertEquals("IMG", badge("photo.txt", "image/jpeg"), "a picture named .txt is still a picture")
            assertEquals("PDF", badge("paper.md", "application/pdf"))
        }

    @Test
    fun sizes_read_in_binary_units() =
        runTest {
            assertEquals("0 B", GalleryFormat.size(0).resolve())
            assertEquals("512 B", GalleryFormat.size(512).resolve())
            assertEquals("1.0 KiB", GalleryFormat.size(1024).resolve())
            assertEquals("1.5 KiB", GalleryFormat.size(1536).resolve())
            assertEquals("1.0 MiB", GalleryFormat.size(1024L * 1024).resolve())
            assertEquals("2.5 GiB", GalleryFormat.size((2.5 * 1024 * 1024 * 1024).toLong()).resolve())
            assertEquals("2.0 TiB", GalleryFormat.size(2L * 1024 * 1024 * 1024 * 1024).resolve())
            assertEquals(
                "2048.0 TiB",
                GalleryFormat.size(2048L * 1024 * 1024 * 1024 * 1024).resolve(),
                "no unit past TiB",
            )
        }

    @Test
    fun ages_are_coarse() =
        runTest {
            val now = 100_000_000_000L
            assertEquals("just now", GalleryFormat.age(now - 30_000, now).resolve())
            assertEquals("1m ago", GalleryFormat.age(now - 60_000, now).resolve())
            assertEquals("5m ago", GalleryFormat.age(now - 5 * 60_000, now).resolve())
            assertEquals("3h ago", GalleryFormat.age(now - 3 * 3_600_000, now).resolve())
            assertEquals("2d ago", GalleryFormat.age(now - 2 * 86_400_000L, now).resolve())
            assertEquals("3w ago", GalleryFormat.age(now - 21 * 86_400_000L, now).resolve())
            assertEquals("1y ago", GalleryFormat.age(now - 400 * 86_400_000L, now).resolve())
        }

    /** A clock that moved backwards must not render a negative age. */
    @Test
    fun a_future_timestamp_reads_as_just_now() =
        runTest {
            assertEquals("just now", GalleryFormat.age(createdAt = 2_000, now = 1_000).resolve())
        }

    @Test
    fun a_finished_batch_counts_honestly_and_reads_as_english() =
        runTest {
            assertEquals("1 file added to the vault.", GalleryFormat.importedCount(1).resolve())
            assertEquals("48 files added to the vault.", GalleryFormat.importedCount(48).resolve())
            // Not "0 files added": a batch where everything failed should not read like a success with
            // an awkward number in it.
            assertEquals("Nothing was added.", GalleryFormat.importedCount(0).resolve())
        }

    /**
     * Failed files are counted **without naming a cause**.
     *
     * This line used to say "couldn't be read", which was true while an unreadable source was the only
     * way an import could fail. An import can now be filed into an album as it is created, so a
     * destination that disappeared mid-batch fails the file as well — and blaming the file for that
     * would send someone hunting for corruption that is not there.
     */
    @Test
    fun failed_files_are_counted_without_claiming_why() =
        runTest {
            assertEquals("1 file wasn't added.", GalleryFormat.failedCount(1).resolve())
            assertEquals("2 files weren't added.", GalleryFormat.failedCount(2).resolve())

            for (count in listOf(1, 3)) {
                val copy = GalleryFormat.failedCount(count).resolve().lowercase()
                for (cause in listOf("read", "corrupt", "album", "too big")) {
                    assertFalse(cause in copy, "it does not name a cause it cannot know: $copy")
                }
            }
        }

    @Test
    fun the_delete_offer_says_how_many_originals_it_means() =
        runTest {
            assertEquals("Delete original", GalleryFormat.deleteOriginals(1).resolve())
            assertEquals("Delete 12 originals", GalleryFormat.deleteOriginals(12).resolve())
        }

    /** The offer's dialog asks the same thing as a question — a sentence of its own, not the label plus a mark. */
    @Test
    fun the_delete_dialog_asks_about_the_same_originals() =
        runTest {
            assertEquals("Delete original?", GalleryFormat.deleteOriginalsQuestion(1).resolve())
            assertEquals("Delete 12 originals?", GalleryFormat.deleteOriginalsQuestion(12).resolve())
        }

    @Test
    fun a_partial_deletion_is_reported_as_a_partial_deletion() =
        runTest {
            assertEquals("3 originals deleted.", GalleryFormat.deletedOriginals(deleted = 3, requested = 3).resolve())
            assertEquals("1 original deleted.", GalleryFormat.deletedOriginals(deleted = 1, requested = 1).resolve())
            // The honest shape of a provider that took some and refused the rest. Rounding this up to
            // "3 deleted" would tell someone a file is gone while it is still sitting there.
            assertEquals(
                "2 of 3 originals deleted.",
                GalleryFormat.deletedOriginals(deleted = 2, requested = 3).resolve(),
            )
            assertEquals(
                "No originals were deleted.",
                GalleryFormat.deletedOriginals(deleted = 0, requested = 3).resolve(),
            )
        }

    /**
     * The disclosure's copy, checked against what `docs/THREAT_MODEL.md` actually permits.
     *
     * DESIGN §11 is explicit for the shredder — "reduces the chance of recovery", never "permanently
     * erases" — and deletion here is weaker still: the app asks the system, and the system decides.
     * Wear-levelling can leave copies of the data in flash the filesystem never addresses again.
     * This test is the guard on the wording, because nothing else would notice it drifting.
     */
    @Test
    fun the_disclosure_claims_only_what_we_can_stand_behind() =
        runTest {
            // Both sentences: the one for a single file and the one for many are separate lines.
            for (count in listOf(1, 3)) {
                val copy = GalleryFormat.deleteOriginalsDisclosure(count).resolve().lowercase()

                assertTrue("reduce" in copy, "it must say the claim it can make, got: $copy")
                assertTrue("wear" in copy || "flash" in copy, "the limitation has to be stated, got: $copy")
                for (overclaim in listOf("permanent", "erase", "unrecoverable", "securely", "forever", "wipe")) {
                    assertFalse(overclaim in copy, "the copy promises more than the threat model allows: $overclaim")
                }
            }
        }

    @Test
    fun the_disclosure_says_the_vault_keeps_its_own_copy() =
        runTest {
            // Because the question a user actually has at that dialog is "am I about to lose this?"
            for (count in listOf(1, 3)) {
                val copy = GalleryFormat.deleteOriginalsDisclosure(count).resolve().lowercase()
                assertTrue("vault" in copy && "encrypted" in copy, "got: $copy")
            }
        }

    /**
     * Only the stages that cannot be measured are named. The encrypt is the ordinary case and the
     * card's heading already says which file of how many, so labelling it would add a line to every
     * import that tells the reader nothing.
     */
    @Test
    fun only_the_stages_with_nothing_to_measure_are_named() =
        runTest {
            assertEquals(null, GalleryFormat.stageLabel(ImportStage.ENCRYPTING), "the ordinary case says nothing")
            assertEquals(null, GalleryFormat.stageLabel(null), "and neither does a stage not worth naming yet")

            for (stage in listOf(ImportStage.FETCHING, ImportStage.COPYING, ImportStage.FINISHING)) {
                assertTrue(
                    GalleryFormat.stageLabel(stage)?.resolve()?.isNotBlank() == true,
                    "a stage with no bar to draw has to explain itself, got none for $stage",
                )
            }
        }

    /**
     * The wait must not be called a download. We cannot tell a provider downloading a file from one
     * that is merely slow — no Android API says — and naming the wrong one is exactly the kind of
     * small lie hard rule 6 exists to prevent. This test is the guard on that wording, because
     * nothing else would notice it drifting.
     */
    @Test
    fun the_wait_does_not_claim_to_know_what_the_platform_is_doing() =
        runTest {
            val copy = GalleryFormat.stageLabel(ImportStage.FETCHING)!!.resolve().lowercase()

            assertTrue("waiting" in copy, "it says what we know — that we are waiting — got: $copy")
            for (guess in listOf("download", "fetch", "cloud", "network", "server")) {
                assertFalse(guess in copy, "the label claims something we cannot know: $guess")
            }
        }

    /**
     * An empty grid is three situations, and the copy is the only thing that tells them apart. The
     * failure this guards is specific: saying "nothing in the vault yet" inside an empty album tells
     * someone with five hundred encrypted files that their vault is empty.
     */
    @Test
    fun each_empty_listing_says_something_different() =
        runTest {
            val vault = GalleryFormat.emptyListing(GalleryScope.WholeVault, unreadable = false).resolve()
            val album = GalleryFormat.emptyListing(GalleryScope.Album, unreadable = false).resolve()
            val unfiled = GalleryFormat.emptyListing(GalleryScope.Unfiled, unreadable = false).resolve()

            assertEquals(3, setOf(vault, album, unfiled).size, "three situations, three answers")
            assertTrue(
                "nothing in the vault" in vault.lowercase(),
                "the empty vault is the only one that may say the vault is empty: $vault",
            )
            // Mentioning the vault is fine and useful — the album copy says where to select items from.
            // What must not happen is either of these telling a user with a full vault that it is empty.
            assertFalse("nothing in the vault" in album.lowercase(), "an empty album is not an empty vault: $album")
            assertFalse("nothing in the vault" in unfiled.lowercase(), "nor is a fully filed one: $unfiled")
            assertTrue("album" in album.lowercase(), "and it names what is actually empty: $album")
        }

    /**
     * Nothing unfiled means everything **has** been filed. That is a success, so it must not read as
     * a lack — "no items" there would make a tidy vault sound broken.
     */
    @Test
    fun nothing_unfiled_reads_as_an_achievement_rather_than_an_absence() =
        runTest {
            val copy = GalleryFormat.emptyListing(GalleryScope.Unfiled, unreadable = false).resolve().lowercase()

            assertTrue("filed" in copy, "it says what is true — everything is filed: $copy")
            for (lack in listOf("no items", "nothing in", "empty")) {
                assertFalse(lack in copy, "a fully filed vault is not a shortage: $copy")
            }
        }

    /**
     * **A listing that could not be read is not a listing with nothing in it**, and the grid is empty
     * in both cases. Every one of the three empty-listing answers asserts something about the vault's
     * contents, which is exactly what a failed read cannot know: "nothing in the vault yet" after the
     * index failed to open tells someone their files are gone.
     *
     * So the unreadable answer is the same whatever the scope — it describes the read, not the vault —
     * and claims nothing about what is or is not in there.
     */
    @Test
    fun an_unreadable_listing_claims_nothing_about_what_is_in_the_vault() =
        runTest {
            val scopes = listOf(GalleryScope.WholeVault, GalleryScope.Album, GalleryScope.Unfiled)

            val answers = scopes.map { GalleryFormat.emptyListing(it, unreadable = true).resolve() }
            assertEquals(1, answers.toSet().size, "the read failed; the scope tells us nothing more")

            val copy = answers.first()
            val lower = copy.lowercase()
            assertTrue(
                listOf("couldn't", "could not").any { it in lower },
                "it says the read failed: $copy",
            )
            for (claim in listOf("nothing in", "no items", "empty", "yet", "everything is filed")) {
                assertFalse(claim in lower, "a failed read may not claim an absence: $copy")
            }
            for (scope in scopes) {
                assertFalse(
                    GalleryFormat.emptyListing(scope, unreadable = false).resolve() == copy,
                    "and it is not one of the ordinary answers: $copy",
                )
            }
        }

    /**
     * The album grid's teaching copy is **withheld** rather than replaced when the listing failed.
     *
     * Unlike the item grid, that screen still has something true on it — the Unfiled entry leads
     * somewhere whether or not the albums could be read — and the banner directly above already says
     * the read failed. A second line saying so would be the same sentence twice; "No albums yet" would
     * be an absence nobody established.
     */
    @Test
    fun an_unreadable_album_listing_says_nothing_rather_than_claiming_there_are_none() {
        assertNull(
            GalleryFormat.noAlbums(unreadable = true),
            "the banner above has already said the only thing that is known",
        )
        assertNotNull(
            GalleryFormat.noAlbums(unreadable = false),
            "but a vault that genuinely has no albums is still taught what they are for",
        )
    }

    /**
     * The no-albums copy has to teach two things: what an album is for, and what it is **not**.
     * Everything in the vault is encrypted either way, and a user who reads "album" as "extra lock"
     * has been misled by omission — the one place this screen could overstate what the app does.
     */
    @Test
    fun the_no_albums_copy_explains_grouping_and_does_not_promise_protection() =
        runTest {
            val copy = assertNotNull(GalleryFormat.noAlbums(unreadable = false)).resolve()
            val lower = copy.lowercase()

            assertTrue("album" in lower, "it names the thing: $copy")
            assertTrue(
                listOf("group", "find").any { it in lower },
                "and says what one is for, since a blank grid teaches nothing: $copy",
            )
            assertTrue(
                "encrypted either way" in lower,
                "and that grouping is not what protects the files: $copy",
            )
            for (claim in listOf("lock", "protect", "secure", "password", "safer")) {
                assertFalse(claim in lower, "an album is not a $claim: $copy")
            }
        }

    /**
     * The two draft problems read as what they are: one is something to finish, the other is
     * something that did not happen.
     *
     * The failure line has to say **nothing was created**, because that is the question someone
     * staring at a dialog that did not close actually has — and it is true: the vault seals the name
     * before it writes the row, so a refused create leaves no half-made album in the grid to hunt for.
     * Neither line may read as destruction, since nothing here destroys anything.
     */
    @Test
    fun the_draft_problems_say_what_the_state_of_the_world_is() =
        runTest {
            val missing = GalleryFormat.albumDraftProblem(AlbumDraftProblem.NameMissing).resolve()
            val failed = GalleryFormat.albumDraftProblem(AlbumDraftProblem.CreateFailed).resolve()

            assertTrue("name" in missing.lowercase(), "it names what is missing: $missing")
            for (blame in listOf("error", "failed", "invalid", "wrong")) {
                assertFalse(blame in missing.lowercase(), "an unfinished field is not a fault: $missing")
            }

            assertTrue(
                "nothing was created" in failed.lowercase(),
                "the user needs to know there is no half-made album: $failed",
            )
            for (claim in listOf("deleted", "lost", "removed", "corrupt")) {
                assertFalse(claim in failed.lowercase(), "a refused create destroys nothing: $failed")
            }

            // A refused rename is a different statement of fact: the album is still there, under the name
            // it had. "Nothing was created" would be true and useless; this has to name the old name.
            val renameFailed = GalleryFormat.albumDraftProblem(AlbumDraftProblem.RenameFailed).resolve().lowercase()
            assertTrue("old name" in renameFailed, "it says what the album answers to now: $renameFailed")
            assertFalse("nothing was created" in renameFailed, "nothing was being created: $renameFailed")
        }

    /**
     * **The filing actions are moves, and the words have to say so.**
     *
     * An item is in at most one album, so filing something already filed takes it out of where it was.
     * "Add to album" would imply a second copy — of an encrypted file, in a vault — which is a claim
     * about what the user possesses, and the one this surface could most easily make by accident.
     *
     * The other direction must not read as deletion: that button sits where a shred button will
     * eventually sit, on a screen full of selected files, so "remove" is avoided for being what every
     * other app's delete button says.
     */
    @Test
    fun the_filing_actions_read_as_moves_and_not_as_copies_or_deletions() =
        runTest {
            val into = GalleryFormat.moveToAlbum().resolve().lowercase()
            assertTrue("move" in into, "it is a move: $into")
            assertFalse("add" in into, "'add' implies a second copy: $into")
            assertFalse("copy" in into, into)

            val out = GalleryFormat.unfileSelection().resolve().lowercase()
            for (claim in listOf("delete", "remove", "shred", "erase")) {
                assertFalse(claim in out, "taking an item out of an album destroys nothing: $out")
            }
            assertTrue("album" in out, "it says what it takes them out of: $out")
        }

    /**
     * The chooser explains the one-album rule, because that is what makes this a move rather than an
     * addition — and it is the only place the user is told.
     */
    @Test
    fun the_chooser_explains_that_an_item_is_in_one_album() =
        runTest {
            val copy = GalleryFormat.chooserExplanation(3).resolve().lowercase()

            assertTrue("3 items" in copy, "it says how many are moving: $copy")
            assertTrue("one album" in copy, "and the rule that makes this a move: $copy")
            assertTrue("leaves" in copy, "and what happens to anything already filed: $copy")
            assertFalse("copy" in copy, copy)

            assertTrue("this item" in GalleryFormat.chooserExplanation(1).resolve().lowercase(), "not '1 items'")
        }

    /**
     * The move's report follows the import's deleted-originals wording rather than inventing a third
     * style for the same shape of news: "4 of 5" when some did not make it, and the reason stated rather
     * than guessed at.
     */
    @Test
    fun the_move_report_says_how_many_actually_moved() =
        runTest {
            val partial = GalleryFormat.movedCount(4, 5, FilingDestination.Album).resolve().lowercase()
            assertTrue("4 of 5" in partial, "both numbers, or a half-move reads as a clean one: $partial")
            assertTrue("no longer in the vault" in partial, "and why the rest did not: $partial")

            assertTrue(
                "1 item" in GalleryFormat.movedCount(1, 1, FilingDestination.Album).resolve(),
                "not '1 items'",
            )
            assertTrue(
                "nothing" in GalleryFormat.movedCount(0, 2, FilingDestination.Album).resolve().lowercase(),
                "zero reads as nothing happening, not as a count",
            )

            // The out-of-an-album wording stays clear of deletion here too, where it is reporting a
            // completed action and a user skimming would most easily misread it.
            val unfiled = GalleryFormat.movedCount(2, 2, FilingDestination.Unfiled).resolve().lowercase()
            assertTrue("out of the album" in unfiled, unfiled)
            for (claim in listOf("deleted", "removed", "gone")) {
                assertFalse(claim in unfiled, "nothing was destroyed: $unfiled")
            }
        }

    /**
     * **Every count branch has to read as English.** The destination phrase used to be shared by all of
     * them, so a possessive chosen for the plural turned the singular into "1 item taken out of their
     * album" — which is what shipped, because the only test of this wording used a plural count.
     *
     * "The album" rather than "its"/"their": taking items out is only ever offered from inside one album,
     * so there is exactly one album to refer to, and the same phrase is then correct at every count.
     */
    @Test
    fun the_move_report_agrees_with_its_own_count() =
        runTest {
            for (destination in FilingDestination.entries) {
                for ((moved, requested) in listOf(0 to 2, 1 to 1, 2 to 2, 4 to 5)) {
                    val copy = GalleryFormat.movedCount(moved, requested, destination).resolve()
                    val lower = copy.lowercase()
                    assertFalse("their" in lower, "no possessive that only fits a plural: $copy")
                    assertFalse("its album" in lower, "nor one that only fits a singular: $copy")
                    if (moved == 1) {
                        assertFalse("1 items" in copy, "singular count, singular noun: $copy")
                        assertTrue("1 item " in copy, copy)
                    }
                }
            }
        }

    /**
     * Each destination's report is a whole sentence of its own, for every count — read one by one,
     * because a sentence per case can be wrong in one case while the others read fine.
     */
    @Test
    fun the_move_report_reads_as_it_did_for_each_destination() =
        runTest {
            fun moved(
                moved: Int,
                requested: Int,
                destination: FilingDestination,
            ) = GalleryFormat.movedCount(moved, requested, destination)

            assertEquals("Nothing was moved into the album.", moved(0, 2, FilingDestination.Album).resolve())
            assertEquals("1 item moved into the album.", moved(1, 1, FilingDestination.Album).resolve())
            assertEquals("3 items moved into the album.", moved(3, 3, FilingDestination.Album).resolve())
            assertEquals(
                "4 of 5 moved into the album. The rest are no longer in the vault.",
                moved(4, 5, FilingDestination.Album).resolve(),
            )
            assertEquals("Nothing was taken out of the album.", moved(0, 2, FilingDestination.Unfiled).resolve())
            assertEquals("1 item taken out of the album.", moved(1, 1, FilingDestination.Unfiled).resolve())
            assertEquals("2 items taken out of the album.", moved(2, 2, FilingDestination.Unfiled).resolve())
            assertEquals(
                "4 of 5 taken out of the album. The rest are no longer in the vault.",
                moved(4, 5, FilingDestination.Unfiled).resolve(),
            )
            assertEquals(
                "1 of 2 taken out of the album. The rest are no longer in the vault.",
                moved(1, 2, FilingDestination.Unfiled).resolve(),
                "a partial move of one is still the partial sentence",
            )
        }

    /**
     * The delete confirmation is the one piece of copy on the album surface that has to **correct** an
     * expectation rather than confirm one.
     *
     * Folder semantics say: delete the folder, lose what is in it. The opposite happens — an album is a
     * label, so every file survives and becomes unfiled. So the copy has to say the items stay *and*
     * where they go, and must never imply deletion of files, freeing of space, or permanence of
     * anything but the album.
     */
    @Test
    fun the_delete_confirmation_corrects_the_folder_expectation() =
        runTest {
            for (count in listOf(1, 2, 37)) {
                val copy = GalleryFormat.deleteAlbumExplanation(count).resolve()
                val lower = copy.lowercase()

                assertTrue("stay" in lower, "it says the items are kept: $copy")
                assertTrue("unfiled" in lower, "and where they go, or they look lost: $copy")
                assertTrue("only the album" in lower, "and what is actually deleted: $copy")
                for (claim in listOf("space", "free up", "permanent", "forever", "can't be undone")) {
                    assertFalse(claim in lower, "deleting an album is none of that: $copy")
                }
            }

            assertTrue("37 items" in GalleryFormat.deleteAlbumExplanation(37).resolve(), "it says how many")
            assertFalse("1 items" in GalleryFormat.deleteAlbumExplanation(1).resolve(), "not '1 items'")
        }

    /**
     * An empty album gets the short version. There is nothing in it to reassure anyone about, and copy
     * insisting on safety where no risk exists reads as a warning.
     */
    @Test
    fun an_empty_album_is_not_reassured_about_its_contents() =
        runTest {
            val copy = GalleryFormat.deleteAlbumExplanation(0).resolve().lowercase()

            assertTrue("empty" in copy, copy)
            assertFalse("unfiled" in copy, "nothing to move, so nothing to say about where: $copy")
        }

    /**
     * **A count we do not have yet is not a count of zero.** The album heading appears as soon as the
     * album itself is known, which is independent of its item listing's first emission — so Delete
     * album is reachable while the item list is still empty for want of having arrived. Passing that
     * emptiness through would tell someone holding five hundred filed files that the album is empty,
     * in the one dialog whose whole job is to be exactly right about what is at stake.
     *
     * The unknown answer states the rule without a number: true of an album with one item and of one
     * with a thousand, and it cannot be read as "empty".
     */
    @Test
    fun an_album_whose_contents_are_not_known_yet_is_not_called_empty() =
        runTest {
            val copy = GalleryFormat.deleteAlbumExplanation(null).resolve()
            val lower = copy.lowercase()

            assertFalse("empty" in lower, "we have not read the listing; we cannot say that: $copy")
            assertTrue("stay" in lower, "it still says the items are kept: $copy")
            assertTrue("unfiled" in lower, "and where they go: $copy")
            assertTrue("only the album" in lower, "and what is actually deleted: $copy")
            assertFalse(
                Regex("""\d""").containsMatchIn(copy),
                "and it names no number, because it does not have one: $copy",
            )
            assertFalse(
                copy == GalleryFormat.deleteAlbumExplanation(0).resolve(),
                "an unknown count is not the empty answer: $copy",
            )
        }

    /**
     * A failed delete must **not** claim nothing changed.
     *
     * The vault unfiles the items and then deletes the album row, with no transaction spanning the two,
     * so "nothing changed" might be false: interrupted between them, the items are already unfiled. The
     * copy says the one thing that is certainly still true — every file is still in the vault — and
     * admits the rest.
     */
    @Test
    fun a_failed_delete_does_not_promise_that_nothing_changed() =
        runTest {
            val copy = GalleryFormat.deleteAlbumFailed().resolve().lowercase()

            assertFalse("nothing was changed" in copy, "it cannot promise that: $copy")
            assertFalse("nothing changed" in copy, "it cannot promise that: $copy")
            assertTrue("still in your vault" in copy, "it says what is certainly true: $copy")
            assertTrue("may already" in copy, "and admits what it cannot be sure of: $copy")
        }

    /**
     * An album that has disappeared says where its contents went, for the same reason the confirmation
     * does: the grid the user is looking at has just emptied, which is what losing them would look like.
     */
    @Test
    fun the_missing_album_notice_says_where_the_items_went() =
        runTest {
            val copy = GalleryFormat.albumGone().resolve().lowercase()

            assertTrue("unfiled" in copy, copy)
            for (claim in listOf("deleted", "lost", "gone for good")) {
                assertFalse(claim in copy, "the files are none of those: $copy")
            }
            assertTrue("album" in GalleryFormat.backToAlbums().resolve().lowercase(), "the way out says where it leads")
        }

    /** The affordance and the dialog it opens use one name for one thing. */
    @Test
    fun the_create_affordance_and_its_dialog_agree() =
        runTest {
            val newAlbum = GalleryFormat.newAlbum().resolve()
            val nameLabel = GalleryFormat.albumNameLabel().resolve()
            assertTrue("album" in newAlbum.lowercase(), newAlbum)
            assertTrue("album" in nameLabel.lowercase(), nameLabel)
        }

    /**
     * An album tile's caption reads sensibly at zero and one, and "Empty" rather than "0 items" —
     * a freshly created album is the ordinary state of one, so it should read as a fact rather than
     * a fault.
     */
    @Test
    fun an_album_subtitle_counts_items_and_names_the_empty_case() =
        runTest {
            assertEquals("Empty", GalleryFormat.albumSubtitle(0).resolve())
            assertEquals("1 item", GalleryFormat.albumSubtitle(1).resolve(), "not '1 items'")
            assertEquals("12 items", GalleryFormat.albumSubtitle(12).resolve())
        }

    /**
     * **An album is never a lock.** No padlock, no "protected", nothing implying a security boundary
     * that does not exist: per-album keys are not in this app, and a caption suggesting otherwise is
     * the easiest way to break the honesty rule by accident. Checked as a rule rather than trusted
     * to review, because this caption is the one a later change is most likely to embellish.
     */
    @Test
    fun an_album_subtitle_never_claims_the_album_protects_anything() =
        runTest {
            val captions = listOf(0, 1, 2, 99).map { GalleryFormat.albumSubtitle(it).resolve().lowercase() }

            for (caption in captions) {
                for (claim in listOf("lock", "protect", "secure", "private", "encrypt", "safe", "hidden")) {
                    assertFalse(claim in caption, "an album organises; it does not $claim: $caption")
                }
            }
        }

    /**
     * The selection count has to read sensibly at zero, which is a state the user can reach without
     * asking for it: a selected item can leave the listing — shredded, or moved out of the album
     * being viewed — and the mode stays. "0 selected" reads like a malfunction where "None selected"
     * reads like a fact.
     */
    @Test
    fun the_selected_count_reads_sensibly_at_zero_and_one() =
        runTest {
            assertEquals("None selected", GalleryFormat.selectedCount(0).resolve())
            assertEquals("1 selected", GalleryFormat.selectedCount(1).resolve(), "not '1 items'")
            assertEquals("7 selected", GalleryFormat.selectedCount(7).resolve())
        }

    /**
     * **The load-bearing sentence of the import card**, and the one that has to be said before
     * anything happens: a lock or a background ends the batch, and afterwards there is nobody left
     * to tell.
     */
    @Test
    fun the_keep_open_notice_warns_before_the_fact() =
        runTest {
            val copy = GalleryFormat.keepOpenNotice(ImportStage.ENCRYPTING).resolve().lowercase()

            assertTrue("keep" in copy, "it asks for the one thing that helps: $copy")
            assertTrue("stops the import" in copy, "and says what the cost is: $copy")
        }

    /**
     * **The clause the user is owed while a provider is still sending the file**: stopping ends the
     * import, but nothing can call the transfer back, so on a metered connection it is their data
     * being spent after they believe they have stopped (docs/ARCHITECTURE.md).
     */
    @Test
    fun a_fetch_admits_that_the_download_carries_on() =
        runTest {
            val waiting = GalleryFormat.keepOpenNotice(ImportStage.FETCHING).resolve().lowercase()

            assertTrue("download" in waiting, "it names what carries on: $waiting")
            assertTrue("keep" in waiting, "without losing the warning it is appended to: $waiting")
        }

    @Test
    fun stopping_during_a_fetch_says_the_file_is_still_coming() =
        runTest {
            val stopping = GalleryFormat.stoppingNotice(ImportStage.FETCHING).resolve().lowercase()

            assertTrue("download" in stopping, "it says the transfer is still running: $stopping")
            assertTrue("cannot be cancelled" in stopping, "and that nothing can call it back: $stopping")
            assertTrue("data" in stopping, "which is the cost that makes it worth saying: $stopping")
        }

    /**
     * **And it is said only while it is true**, which is the whole reason the stage is surfaced.
     *
     * Each stage asserted on its own rather than as a group: a group assertion passes while one
     * member is wrong, and these three are wrong for different reasons — a stop during the encrypt
     * leaves no transfer running at all, and a streaming provider's transfer ends when the stream
     * closes.
     */
    @Test
    fun no_other_stage_claims_a_download_is_running() =
        runTest {
            // Derived from the enum rather than listed: a stage added later has to answer this question
            // instead of being quietly exempt from it.
            for (stage in ImportStage.entries.filter { it != ImportStage.FETCHING }) {
                val keepOpen = GalleryFormat.keepOpenNotice(stage).resolve()
                val stopping = GalleryFormat.stoppingNotice(stage).resolve()
                assertFalse("download" in keepOpen.lowercase(), "$stage has nothing downloading: $keepOpen")
                assertFalse("download" in stopping.lowercase(), "$stage has nothing to call back: $stopping")
            }
        }

    @Test
    fun a_batch_with_no_stage_yet_claims_nothing_either() =
        runTest {
            // The picker is still open, or the batch has not reached a file: there is no transfer to
            // describe, and the card that shows this has no stage to read.
            assertFalse("download" in GalleryFormat.keepOpenNotice(null).resolve().lowercase())
            assertFalse("download" in GalleryFormat.stoppingNotice(null).resolve().lowercase())
        }

    /**
     * The two notices, each with and without the download sentence: four whole lines, read one by
     * one, since each is its own resource now rather than one sentence with a clause added.
     */
    @Test
    fun the_import_notices_read_as_they_did() =
        runTest {
            val keepOpen = "Keep DarkChamber open — locking the vault or leaving the app stops the import."
            val stopping = "Stopping — this may take a moment. Everything already added stays in the vault."
            assertEquals(keepOpen, GalleryFormat.keepOpenNotice(ImportStage.ENCRYPTING).resolve())
            assertEquals(
                "$keepOpen The download itself carries on either way.",
                GalleryFormat.keepOpenNotice(ImportStage.FETCHING).resolve(),
            )
            assertEquals(stopping, GalleryFormat.stoppingNotice(ImportStage.ENCRYPTING).resolve())
            assertEquals(
                "$stopping The file is still downloading — that cannot be cancelled, and it may use data.",
                GalleryFormat.stoppingNotice(ImportStage.FETCHING).resolve(),
            )
        }

    /**
     * The stopping notice keeps the half that stops a stop feeling like a loss, and still promises
     * neither an instant stop nor a slow one — which wait it is in depends on where the stop lands.
     */
    @Test
    fun stopping_still_says_what_is_already_safe() =
        runTest {
            val copy = GalleryFormat.stoppingNotice(ImportStage.ENCRYPTING).resolve().lowercase()

            assertTrue("stays in the vault" in copy, "nothing already added is at risk: $copy")
            assertFalse("immediately" in copy, "no promise of an instant stop: $copy")
        }

    /** Each named stage says something different, or the label is decoration rather than information. */
    @Test
    fun the_named_stages_are_told_apart() =
        runTest {
            val labels =
                listOf(ImportStage.FETCHING, ImportStage.COPYING, ImportStage.FINISHING)
                    .map { GalleryFormat.stageLabel(it)?.resolve() }

            assertEquals(labels.size, labels.distinct().size, "two stages reading alike explain nothing: $labels")
        }

    /**
     * The camera button opens the camera; it takes nothing. A name that said "Take photo" would
     * promise a capture from the gallery, and the button is a round drawing with no text, so these
     * are its only words.
     */
    @Test
    fun the_camera_button_says_it_opens_the_camera() =
        runTest {
            assertEquals("Open camera", GalleryFormat.openCamera().resolve())
        }

    /**
     * A preview whose bytes failed their tag is spoken as exactly that: it could not be checked.
     * Not tampering and not corruption — a failed tag cannot say which — and nothing about the item
     * itself, whose own bytes are separate and may be fine.
     */
    @Test
    fun an_unverified_preview_says_only_that_it_could_not_be_checked() =
        runTest {
            val copy = GalleryFormat.unverifiedPreview().resolve()
            val lower = copy.lowercase()

            assertTrue("preview" in lower, "it is about the preview: $copy")
            assertTrue("verif" in lower, "and says it could not be verified: $copy")
            for (claim in listOf("tamper", "corrupt", "damaged", "broken", "file", "photo", "item")) {
                assertFalse(claim in lower, "a failed tag on a preview claims nothing more: $copy")
            }
        }

    /**
     * The tile's mark for a preview that failed its check is a "!" — which a screen reader reads as
     * "exclamation mark", saying nothing. So the badge speaks the words instead, and the tile, which
     * merges its children, announces them beside the name.
     */
    @Test
    fun a_tile_whose_preview_failed_its_check_says_so_to_a_screen_reader() {
        val photo = GalleryItemMeta.Readable("beach.jpg", "image/jpeg")
        assertEquals(GalleryFormat.unverifiedPreview(), GalleryFormat.badgeSpoken(photo, previewUnverified = true))
    }

    /**
     * Everywhere else the badge reads as itself. An intact tile's type badge ("IMG", "PDF") is fine as
     * text and adds nothing to the words; a tile whose name will not open already says so in its
     * name, so its "!" must not claim anything about a preview it never asked for.
     */
    @Test
    fun an_intact_or_unnamed_tile_says_nothing_about_a_preview() {
        assertNull(
            GalleryFormat.badgeSpoken(GalleryItemMeta.Readable("beach.jpg", "image/jpeg"), previewUnverified = false),
        )
        assertNull(GalleryFormat.badgeSpoken(GalleryItemMeta.Unreadable, previewUnverified = false))
        assertNull(
            GalleryFormat.badgeSpoken(GalleryItemMeta.Unreadable, previewUnverified = true),
            "no preview is asked for",
        )
    }

    /**
     * The collapsed control names the order the grid is in, so every order needs a label of its own —
     * two orders reading alike would make the control say nothing while appearing to.
     */
    @Test
    fun every_order_has_a_label_of_its_own() =
        runTest {
            val labels = GalleryOrder.entries.map { GalleryFormat.orderLabel(it).resolve() }

            assertEquals(labels.size, labels.distinct().size, "two orders reading alike: $labels")
            assertTrue(labels.none { it.isBlank() }, "an unlabelled order cannot be chosen: $labels")
            assertEquals("Newest", GalleryFormat.orderLabel(GalleryOrder.Newest).resolve())
            assertEquals("Oldest", GalleryFormat.orderLabel(GalleryOrder.Oldest).resolve())
            assertEquals("A–Z", GalleryFormat.orderLabel(GalleryOrder.NameAsc).resolve())
            assertEquals("Z–A", GalleryFormat.orderLabel(GalleryOrder.NameDesc).resolve())
        }

    /**
     * **A search that matched nothing is not a listing with nothing in it**, and the grid is empty in
     * both cases — the same shape of confusion the unreadable answer exists for.
     *
     * Every per-scope answer asserts something about what is in the vault, and all three would be
     * false here: a search for "tax" inside a full album must not say the album is empty, and on the
     * whole vault it must not say the vault is. So this answer talks about the search.
     */
    @Test
    fun a_search_that_matched_nothing_claims_no_absence() =
        runTest {
            val scopes = listOf(GalleryScope.WholeVault, GalleryScope.Album, GalleryScope.Unfiled)

            val answers = scopes.map { GalleryFormat.emptyListing(it, unreadable = false, searching = true).resolve() }
            assertEquals(1, answers.toSet().size, "the query is what came up empty; the scope adds nothing")

            val copy = answers.first()
            val lower = copy.lowercase()
            assertTrue("match" in lower, "it says what did not happen — nothing matched: $copy")
            for (claim in listOf("nothing in", "no items", "empty", "yet", "everything is filed")) {
                assertFalse(claim in lower, "a search that found nothing may not claim an absence: $copy")
            }
            for (scope in scopes) {
                assertFalse(
                    GalleryFormat.emptyListing(scope, unreadable = false).resolve() == copy,
                    "and it is not one of the ordinary answers: $copy",
                )
            }
        }

    /**
     * It also says **what** was searched, because the two ways to get no results that are not the
     * user's mistake are both invisible otherwise: only names are matched (so "pdf" finds nothing),
     * and only this screen is searched (so an album's grid cannot answer for the vault).
     */
    @Test
    fun the_empty_search_answer_says_what_was_searched() =
        runTest {
            val copy = GalleryFormat.emptyListing(GalleryScope.Album, unreadable = false, searching = true).resolve()
            val lower = copy.lowercase()

            assertTrue("name" in lower, "names are what a query is matched against: $copy")
            // Both clauses are load-bearing, and dropping either leaves a sentence that still reads fine:
            // without this one, an album's empty result looks like an answer about the whole vault.
            assertTrue("screen" in lower, "and this screen is all that was searched: $copy")
        }

    /**
     * Precedence, and it only goes one way: a catalog that could not be read must not be described as
     * a search that matched nothing. The query is still in the field when the read fails, so both
     * conditions are true at once and the copy has to pick — "nothing matches" would blame the user's
     * typing for a vault that did not open.
     */
    @Test
    fun a_failed_read_outranks_a_running_search() {
        for (scope in listOf(GalleryScope.WholeVault, GalleryScope.Album, GalleryScope.Unfiled)) {
            assertEquals(
                GalleryFormat.emptyListing(scope, unreadable = true),
                GalleryFormat.emptyListing(scope, unreadable = true, searching = true),
                "a failed read is the reason the grid is empty, whatever is typed",
            )
        }
    }

    /**
     * The five empty-grid answers and the no-albums line, each two sentences on two lines, as written:
     * the line break is part of what is read.
     */
    @Test
    fun the_empty_grid_answers_read_as_they_did() =
        runTest {
            assertEquals(
                "Couldn't read what's in your vault.",
                GalleryFormat.emptyListing(GalleryScope.Album, unreadable = true).resolve(),
            )
            assertEquals(
                "No names match what you typed.\nSearch covers names on this screen — not dates or file types.",
                GalleryFormat.emptyListing(GalleryScope.WholeVault, unreadable = false, searching = true).resolve(),
            )
            assertEquals(
                "Nothing in the vault yet.\nAdd a file to encrypt it.",
                GalleryFormat.emptyListing(GalleryScope.WholeVault, unreadable = false).resolve(),
            )
            assertEquals(
                "Nothing in this album yet.\nSelect items in your vault to file them here.",
                GalleryFormat.emptyListing(GalleryScope.Album, unreadable = false).resolve(),
            )
            assertEquals(
                "Everything is filed.\nNothing is waiting to be sorted.",
                GalleryFormat.emptyListing(GalleryScope.Unfiled, unreadable = false).resolve(),
            )
            assertEquals(
                "No albums yet.\nAlbums group your files so they are easier to find — everything in the vault " +
                    "is encrypted either way.",
                GalleryFormat.noAlbums(unreadable = false)?.resolve(),
            )
        }

    /**
     * Nothing to say, said as nothing — the same shape as `noAlbums`, and for the same reason: an
     * empty string would still occupy a line and make the caller's layout decide what this layer
     * already knows.
     */
    @Test
    fun nothing_is_said_when_a_search_left_nothing_out() {
        assertNull(GalleryFormat.hiddenUnreadable(0))
    }

    /**
     * Items whose names will not open are excluded from results — a query cannot match a name nobody
     * can read — and the exclusion is **stated**, because a search that silently drops them is a way
     * to make tampering invisible (docs/THREAT_MODEL.md).
     */
    @Test
    fun what_a_search_left_out_is_counted_and_reads_as_english() =
        runTest {
            assertEquals(
                "1 item couldn't be read, so it isn't in these results.",
                GalleryFormat.hiddenUnreadable(1)?.resolve(),
            )
            assertEquals(
                "4 items couldn't be read, so they aren't in these results.",
                GalleryFormat.hiddenUnreadable(4)?.resolve(),
            )
        }

    /**
     * And it does not say **why**. Corruption and tampering are indistinguishable from here — a GCM
     * tag mismatch is all that is known — so naming either one is a guess presented as a finding
     * (hard rule 6).
     */
    @Test
    fun what_a_search_left_out_is_not_explained() =
        runTest {
            // Both forms, because an absence asserted against one of two wordings is an absence
            // asserted against half the resource — the singular line can name a cause the plural one does not.
            for (count in listOf(1, 2)) {
                val copy = assertNotNull(GalleryFormat.hiddenUnreadable(count)).resolve().lowercase()

                for (guess in listOf("corrupt", "tamper", "damaged", "modified", "attack", "deleted", "lost")) {
                    assertFalse(guess in copy, "the line names a cause we cannot know: $copy")
                }
            }
        }

    /**
     * The field says what it searches, where a plain "Search" would imply everything on the tile is
     * fair game — the user typing "pdf" or a date is the failure this label is placed to prevent.
     */
    @Test
    fun the_search_field_says_it_searches_names() =
        runTest {
            val label = GalleryFormat.searchNames().resolve()
            assertTrue("name" in label.lowercase(), label)
        }

    /**
     * The tile's album badge draws a mark and a name. Seen together they say "this is in an album
     * called Trip"; announced, the name alone is a stray word between a file name and a size — so
     * the mark is what carries the relationship.
     */
    @Test
    fun the_album_mark_on_a_tile_is_named_for_a_reader() =
        runTest {
            val spoken = GalleryFormat.inAlbum().resolve().lowercase()

            assertTrue("album" in spoken, "it names what the mark means: $spoken")
            assertTrue("in" in spoken, "and that the item is in one: $spoken")
        }

    /**
     * The album overflow is a drawing with no label beside it, so its description is the only thing
     * a screen reader has to go on. It has to name the **subject** — three dots are nothing, and
     * "more" alone does not say more of what.
     */
    @Test
    fun the_album_overflow_names_what_its_menu_acts_on() =
        runTest {
            val spoken = GalleryFormat.albumActions().resolve()

            assertTrue("album" in spoken.lowercase(), "it says what the menu acts on: $spoken")
            assertFalse("dots" in spoken.lowercase(), "and never describes the glyph: $spoken")
            // The album's own name is deliberately absent: the bar above already says which album this
            // screen is, and a decrypted name does not need announcing twice.
            assertEquals("More actions for this album", spoken)
        }

    /**
     * Spoken, the order control has to say what it is. On screen it reads "Newest" beside a
     * chevron, which is a control, a current value and an invitation all at once; announced as
     * "Newest" it is none of them. The chevron itself stays silent for exactly this reason — this
     * description is where that information lives.
     */
    @Test
    fun the_order_control_is_named_as_well_as_shown() =
        runTest {
            for (order in GalleryOrder.entries) {
                val spoken = GalleryFormat.orderControlDescription(order).resolve()

                assertTrue("sort" in spoken.lowercase(), "it says what it controls: $spoken")
                assertTrue(GalleryFormat.orderLabel(order).resolve() in spoken, "and which order is on: $spoken")
            }
            assertEquals("Sort order: Newest", GalleryFormat.orderControlDescription(GalleryOrder.Newest).resolve())
            assertEquals("Sort order: Z–A", GalleryFormat.orderControlDescription(GalleryOrder.NameDesc).resolve())
        }

    /**
     * The offer describes the **screen**, which is knowable, and never how much is hidden, which is
     * not: a finished batch carries counts and no ids, so nobody here can say whether a filter is
     * keeping back one of the new items, all of them or none.
     */
    @Test
    fun the_import_offer_claims_no_number() =
        runTest {
            for (offer in ImportOffer.entries) {
                val copy = GalleryFormat.importOfferExplanation(offer).resolve()

                assertTrue("may" in copy, "it says what might be the case, not what is: $copy")
                for (digit in '0'..'9') {
                    assertFalse(digit in copy, "a count nobody has: $copy")
                }
            }
        }

    /** Two different problems — one hides an item, the other moves it — so not one sentence. */
    @Test
    fun the_two_offers_do_not_share_their_wording() =
        runTest {
            val explanations = ImportOffer.entries.map { GalleryFormat.importOfferExplanation(it).resolve() }
            val actions = ImportOffer.entries.map { GalleryFormat.importOfferAction(it).resolve() }

            assertEquals(explanations.size, explanations.distinct().size, "$explanations")
            assertEquals(actions.size, actions.distinct().size, "$actions")
        }

    /** Each offer's explanation and action, as written. */
    @Test
    fun the_import_offers_read_as_they_did() =
        runTest {
            assertEquals(
                "These results are filtered, so what you added may not be among them.",
                GalleryFormat.importOfferExplanation(ImportOffer.ClearSearch).resolve(),
            )
            assertEquals(
                "The grid isn't newest first, so what you added may be further down.",
                GalleryFormat.importOfferExplanation(ImportOffer.ShowNewestFirst).resolve(),
            )
            assertEquals("Clear search", GalleryFormat.importOfferAction(ImportOffer.ClearSearch).resolve())
            assertEquals("Show newest first", GalleryFormat.importOfferAction(ImportOffer.ShowNewestFirst).resolve())
        }

    /**
     * Clearing the search from the summary card is the **same act** the search control performs, so
     * it says the same words — a second phrasing would read as a second, different thing.
     */
    @Test
    fun clearing_the_search_is_worded_the_same_wherever_it_is_offered() {
        assertEquals(GalleryFormat.clearSearch(), GalleryFormat.importOfferAction(ImportOffer.ClearSearch))
    }

    /**
     * Leaving the search **discards the query**, and the label has to carry that. "Done" would read
     * as keeping the filter, which is the opposite of what happens.
     */
    @Test
    fun leaving_the_search_says_the_query_goes() =
        runTest {
            val copy = GalleryFormat.clearSearch().resolve()

            assertTrue("clear" in copy.lowercase(), "it says the query is cleared: $copy")
            assertFalse("done" in copy.lowercase(), "and not that the search is simply finished: $copy")
        }

    /**
     * The album surface's sentences, each as written — the honesty tests above read their claims;
     * these pin every word, one line per case.
     */
    @Test
    fun the_album_lines_read_as_they_did() =
        runTest {
            val chooserRule = "An item is in one album at a time, so anything already in another album leaves it."
            assertEquals("This item will move here. $chooserRule", GalleryFormat.chooserExplanation(1).resolve())
            assertEquals("These 3 items will move here. $chooserRule", GalleryFormat.chooserExplanation(3).resolve())
            assertEquals(
                "No albums yet. Name one and the selection moves into it.",
                GalleryFormat.chooserEmpty().resolve(),
            )
            assertEquals("Delete this album?", GalleryFormat.deleteAlbumQuestion().resolve())
            assertEquals(
                "Everything in this album stays in your vault. It moves to Unfiled, and only the album itself is deleted.",
                GalleryFormat.deleteAlbumExplanation(null).resolve(),
            )
            assertEquals(
                "This album is empty. Only the album is deleted.",
                GalleryFormat.deleteAlbumExplanation(0).resolve(),
            )
            assertEquals(
                "The item in this album stays in your vault. It moves to Unfiled, and only the album itself is deleted.",
                GalleryFormat.deleteAlbumExplanation(1).resolve(),
            )
            assertEquals(
                "The 37 items in this album stay in your vault. They move to Unfiled, and only the album itself is " +
                    "deleted.",
                GalleryFormat.deleteAlbumExplanation(37).resolve(),
            )
            assertEquals(
                "Couldn't delete the album. Everything that was in it is still in your vault, but some of it may " +
                    "already have moved to Unfiled.",
                GalleryFormat.deleteAlbumFailed().resolve(),
            )
            assertEquals(
                "This album isn't in your vault any more.\nAnything that was in it is still there, under Unfiled.",
                GalleryFormat.albumGone().resolve(),
            )
            assertEquals("Back to albums", GalleryFormat.backToAlbums().resolve())
            assertEquals("New album", GalleryFormat.newAlbum().resolve())
            assertEquals("Album name", GalleryFormat.albumNameLabel().resolve())
            assertEquals(
                "Give the album a name first.",
                GalleryFormat.albumDraftProblem(AlbumDraftProblem.NameMissing).resolve(),
            )
            assertEquals(
                "Couldn't create the album. Nothing was created — try again.",
                GalleryFormat.albumDraftProblem(AlbumDraftProblem.CreateFailed).resolve(),
            )
            assertEquals(
                "Couldn't rename the album. It still has its old name.",
                GalleryFormat.albumDraftProblem(AlbumDraftProblem.RenameFailed).resolve(),
            )
            assertEquals("Move to album", GalleryFormat.moveToAlbum().resolve())
            assertEquals("Take out of album", GalleryFormat.unfileSelection().resolve())
            assertEquals("Rename album", GalleryFormat.renameAlbum().resolve())
            assertEquals("Delete album", GalleryFormat.deleteAlbum().resolve())
            assertEquals("In album", GalleryFormat.inAlbum().resolve())
        }

    /** The originals dialog's way out names one original as "it" and more as "them". */
    @Test
    fun keeping_the_originals_agrees_with_their_count() =
        runTest {
            assertEquals("Keep it", GalleryFormat.keepOriginals(1).resolve())
            for (count in listOf(2, 3, 21)) {
                assertEquals("Keep them", GalleryFormat.keepOriginals(count).resolve(), "for $count")
            }
        }

    /** The import's sentences, each as written, one line per case. */
    @Test
    fun the_import_lines_read_as_they_did() =
        runTest {
            val limits =
                "That reduces the chance of recovery, but cannot rule it out: storage hardware moves data around " +
                    "as it wears, and copies can survive where no app can reach them."
            assertEquals(
                "The vault has its own encrypted copy of this file. DarkChamber will ask the system to delete the " +
                    "original. $limits",
                GalleryFormat.deleteOriginalsDisclosure(1).resolve(),
            )
            // Many files have many originals.
            for (count in listOf(3, 21)) {
                assertEquals(
                    "The vault has its own encrypted copy of these $count files. DarkChamber will ask the system to " +
                        "delete the originals. $limits",
                    GalleryFormat.deleteOriginalsDisclosure(count).resolve(),
                )
            }
            assertEquals("Waiting for the file…", GalleryFormat.stageLabel(ImportStage.FETCHING)?.resolve())
            assertEquals("Copying it in…", GalleryFormat.stageLabel(ImportStage.COPYING)?.resolve())
            assertEquals("Finishing…", GalleryFormat.stageLabel(ImportStage.FINISHING)?.resolve())
            assertEquals("Search names", GalleryFormat.searchNames().resolve())
            assertEquals("Done", GalleryFormat.done().resolve())
            assertEquals("Preview couldn't be verified", GalleryFormat.unverifiedPreview().resolve())
        }

    /** The labels the gallery's and the album grid's layouts used to spell themselves, as written. */
    @Test
    fun the_screens_labels_read_as_written() =
        runTest {
            assertEquals("Opening the vault…", GalleryFormat.openingVault().resolve())
            assertEquals("Getting things ready…", GalleryFormat.gettingReady().resolve())
            assertEquals("Rename", GalleryFormat.rename().resolve())
            assertEquals("Renaming…", GalleryFormat.renaming().resolve())
            assertEquals("Create", GalleryFormat.create().resolve())
            assertEquals("Creating…", GalleryFormat.creating().resolve())
            assertEquals("Cancel", GalleryFormat.cancel().resolve())
            assertEquals("Back", GalleryFormat.back().resolve())
            assertEquals("Create and move", GalleryFormat.createAndMove().resolve())
            assertEquals("Moving…", GalleryFormat.moving().resolve())
            assertEquals("OK", GalleryFormat.ok().resolve())
            assertEquals("Keep it", GalleryFormat.keepIt().resolve())
            assertEquals("Delete", GalleryFormat.delete().resolve())
            assertEquals("Deleting…", GalleryFormat.deleting().resolve())
            assertEquals("Add files", GalleryFormat.addFiles().resolve())
            assertEquals("Add photos", GalleryFormat.addPhotos().resolve())
            assertEquals("Select all", GalleryFormat.selectAll().resolve())
            assertEquals("Stop (keeps what's added)", GalleryFormat.stop().resolve())
            assertEquals("Stopping…", GalleryFormat.stopping().resolve())
            assertEquals("That picker wouldn't open. Nothing was added.", GalleryFormat.pickerFailed().resolve())
            assertEquals("Dismiss", GalleryFormat.dismiss().resolve())
            assertEquals("Reading your albums…", GalleryFormat.readingAlbums().resolve())
            assertEquals("Couldn't read your albums. Tap to dismiss.", GalleryFormat.albumsListingFailed().resolve())
            assertEquals("Unfiled", GalleryFormat.unfiled().resolve())
            assertEquals("Not in an album", GalleryFormat.notInAnAlbum().resolve())
            assertEquals("Album", GalleryFormat.album().resolve())
            assertEquals("!", GalleryFormat.damagedMark().resolve())
        }

    /** The import card counts from one, and says of how many. */
    @Test
    fun the_import_card_says_which_file_of_how_many() =
        runTest {
            assertEquals("Importing 1 of 1", GalleryFormat.importing(1, 1).resolve())
            assertEquals("Importing 3 of 12", GalleryFormat.importing(3, 12).resolve())
        }

    @Test
    fun a_tiles_details_are_its_size_then_its_age() =
        runTest {
            assertEquals(
                "50.2 KiB · just now",
                GalleryFormat.tileDetails(51_436, createdAt = 1_000, now = 1_000).resolve(),
            )
            assertEquals(
                "2.2 MiB · 6d ago",
                GalleryFormat.tileDetails(2_400_234, createdAt = 0, now = 6 * 86_400_000L).resolve(),
            )
        }

    /** The banner's own errors; a failed delete is the viewer's shared sentence, so not worded here. */
    @Test
    fun the_banner_words_its_own_errors_and_leaves_the_delete_to_the_viewer() =
        runTest {
            assertEquals(
                "That file couldn't be added to the vault.",
                GalleryFormat.bannerError(GalleryError.ImportFailed)?.resolve(),
            )
            assertEquals(
                "The vault's index couldn't be read. Your files are still encrypted.",
                GalleryFormat.bannerError(GalleryError.ListingFailed)?.resolve(),
            )
            assertEquals(
                "Those items couldn't be moved. They are where they were.",
                GalleryFormat.bannerError(GalleryError.FilingFailed)?.resolve(),
            )
            assertNull(GalleryFormat.bannerError(GalleryError.DeleteFailed))
        }
}
