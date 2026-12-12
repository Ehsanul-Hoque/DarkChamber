# Manual verification — albums

> Scope: the album grid, one album's contents, creating, renaming and deleting an album, moving items in and
> out, and importing into the album on screen. Checks what only a device and a real database file show: album
> **names never appear in the catalog file**, deleting an album **keeps every file**, and counts and covers
> stay current. Run at release, and whenever the album screens, the catalog's listing queries or the
> item-to-album writes change. Setup and sign-off: [`README.md`](./README.md).

## What must be true

A build that fails any of these is not releasable.

1. **An album name never appears in plaintext outside memory** — not in the catalog file, a log line or a crash
   report. The row stores a sealed blob; the name is decrypted only while the vault is unlocked.
2. **Deleting an album deletes no files.** Every item in it stays in the vault, openable, and becomes unfiled.
   The confirmation says so, and says where the items go, before the fact.
3. **Nothing claims an album protects anything.** Every item is encrypted the same way, in an album or not.
   No copy, label or icon suggests a lock, password or boundary. There are no per-album keys
   ([`THREAT_MODEL.md`](../THREAT_MODEL.md)).
4. **An item is in at most one album.** Filing a filed item moves it out of its old album. No copy of the file
   is made, and no wording implies one.
5. **Counts and covers match the vault.** Importing into an album, moving items in or out, and shredding an item
   all update that album's count and cover with no manual refresh.
6. **A damaged album is shown, not hidden.** An album whose name cannot be verified still appears, holds its
   items and can be deleted. It says the name could not be verified, and does not guess tampering or corruption.
7. **The unfiled view is reachable and honest.** Items in no album can always be found there. It is not
   presented as an album and cannot be renamed or deleted.

## What is already automated (run these first)

- **`./gradlew :core:db:testAndroidHostTest :core:db:iosSimulatorArm64Test`** — the three listings including
  unfiled, the batched item-to-album write and its row count, and a listing re-emitting when its items change.
- **`./gradlew :core:vault:testAndroidHostTest :core:vault:iosSimulatorArm64Test`** — names sealed and opened;
  the album listing with counts and covers; create, rename, delete; a rename keeping the row's other columns;
  delete unfiling items **before** removing the row (checked by failing the driver between the two writes);
  an import naming its album.
- **`./gradlew :feature:vault:testAndroidHostTest :feature:vault:iosSimulatorArm64Test`** — tiles and their
  order; create, rename and delete with every refusal; the chooser leaving out the current album; partial
  moves reported with both numbers; the copy rules (no "add", no "remove", no claim that nothing changed when
  it might have).
- **`./gradlew :app:testAndroidHostTest`** — the album screen is pushed, and a double tap on an album opens one
  screen rather than crashing.
- **`./gradlew :konsist:test`** — the security invariants.

## Before you start

You need a vault with a handful of imported files. Read the terminal cautions in [`README.md`](./README.md):
section B depends on counting a whole listing.

## Checklist

A failure in B or F is release-blocking.

### A. The grid

- [ ] A vault with no albums explains what albums are for and shows the entry to the unfiled items — not a
      blank screen.
- [ ] Create an album. It appears with no manual refresh, reading as empty rather than "0 items".
- [ ] Create a second album whose name sorts first. The grid is alphabetical; capital letters do not change
      the order.
- [ ] The unfiled entry has no count, no cover and no "Album" badge, and offers no rename or delete.

### B. Deleting an album keeps its files (property 2)

- [ ] Put several items in an album and delete it. **Before** you confirm, the dialog says the items are kept
      and move to the unfiled view.
- [ ] After confirming, you are back on the grid, the album is gone, and **every item is still in the vault** —
      count them in the whole-vault listing.
- [ ] Those items are in the unfiled view, and each still opens.
- [ ] Nothing in the confirmation says the delete frees space, removes files, or is permanent in a way that
      implies data loss.

### C. Moving items (properties 4 and 5)

- [ ] Select items in the whole vault and move them into an album. The chooser says an item is in one album at
      a time. The wording is a move, not an add.
- [ ] After the move, selecting ends and the report says how many moved.
- [ ] In that album: the items are there, the count matches, and the cover is the newest of them.
- [ ] Move one of them into a *different* album. It leaves the first — check both counts.
- [ ] Inside an album, take items out. They leave the listing, the count drops, and they are in the unfiled
      view. Nothing said "delete" or "remove".
- [ ] With items selected inside an album, the chooser does not offer that album.
- [ ] Select items and open the chooser, then shred one from elsewhere if you can — or clear the selection.
      No chooser is left on screen with nothing to move.

### D. Importing into an album (property 5)

- [ ] Open an album and import files. They land **in that album**: its count rises and they appear in it.
- [ ] Import from the whole vault. Those files are unfiled, and no album's count changes.
- [ ] Start an import inside an album, go back to the grid while it runs, and let it finish. Every file lands
      in the album the import started from.

### E. Renaming

- [ ] Rename an album. The heading and the grid show the new name, and its place in the order updates.
- [ ] Rename it to nothing, or only spaces. It is refused with a message and keeps its old name.

### F. What a device can prove (properties 1 and 3)

- [ ] **No album name in the catalog file.** With the vault locked, search the database's bytes for the names
      you used, in any encoding. On Android,
      `adb shell run-as dev.ehsanfahad.darkchamber strings files/vault/db/catalog.db | grep -i <name>`
      prints nothing (use `cat` piped to `grep -a` if `strings` is missing).
- [ ] **No album name in the logs.** With logging at its most verbose, create, rename, delete and file into
      albums, then search the device log for the names. Nothing — identifiers, sizes and event names only.
- [ ] **No claim of protection.** Read every string on the grid, an album's screen, both dialogs, the chooser,
      the selection bar and every report. None says or implies locked, secured, protected, more private or
      password, and no padlock or shield is drawn.
- [ ] Lock and reopen a vault with albums: the same albums, with the same contents.

### G. A damaged album (property 6)

- [ ] In a throwaway vault, corrupt one album's sealed name if you can. The album still appears, says its name
      could not be verified, lists its items and can be deleted — and the delete still keeps the items.
- [ ] That album offers no rename.

## Sign-off

As in [`README.md`](./README.md). Release-blocking: B and F.
