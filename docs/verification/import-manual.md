# Manual verification — file import, gallery and screen protection

> Scope: the gallery and import. Checks the two platform **file pickers**, the import round-trip through a real
> vault, the **previews**, the offer to **delete the original**, and **screen protection** — the parts that need
> a real picker, image decoder, provider, screenshot and app-switcher snapshot. Run at release, and whenever the
> pickers, the import path, the thumbnail encoders or the host's screen protection change. Setup and sign-off:
> [`README.md`](./README.md).

## What is already automated (run these first)

- **`./gradlew :feature:vault:testAndroidHostTest :feature:vault:iosSimulatorArm64Test`** — the listing
  mapping (a damaged item is listed, not dropped); the import use case (cancel is not an error; the picked file
  is closed on every path); the state machine, including the double-tap guard and a failed listing shown as an
  error rather than an empty vault; size, age and badge formatting.
- **`./gradlew :core:vault:testAndroidHostTest :core:vault:iosSimulatorArm64Test`** — the import round-trip
  and the one-shot-source spill: byte-identical import, no scratch left on success or failure, no spill when the
  source can be reopened.
- **`./gradlew :app:testAndroidHostTest :app:iosSimulatorArm64Test`** — unlocking opens the gallery; locking
  disposes its scope and empties the decrypted image cache; each platform binds a thumbnail encoder.
- **`./gradlew :konsist:test`** — the security invariants, including no networking API and no image loader
  with a disk cache.

The `FilePicker` implementations are only compiled in CI. For the encoders only the sizing arithmetic is
unit-tested; what a real photo looks like is checked below.

## Before you start

Start from a fresh install. You need images (ideally covering the EXIF orientation values, including a
portrait shot), a video large enough to take a while (≥ 200 MB), a PDF, a text file and an audio file.

## Checklist

Every failure here blocks the release.

### Import — Android

- [ ] Create a vault, save the recovery key, unlock. The gallery shows its empty state, **not** a spinner that
      never ends.
- [ ] Tap **Add files** and pick an image. Back in the gallery, a tile appears with the right name, a readable
      size and a recent age.
- [ ] Tap **Add files** and press back without choosing. Nothing is imported and **no error banner** appears.
- [ ] Double-tap **Add files** quickly. Exactly one picker opens.
- [ ] Import a ≥ 200 MB video. It completes, and the tile's size matches the original.
- [ ] Import a file from a cloud provider (Drive, OneDrive) if one is installed. It completes. Drive downloads
      the whole file before handing it over, so this is the blocking open, not the spill — see
      [A file the platform has to fetch](#a-file-the-platform-has-to-fetch).
- [ ] After each import, `tmp/` is empty:
      `adb shell "run-as dev.ehsanfahad.darkchamber ls files/vault/tmp"` prints nothing.

### Import — iOS

- [ ] The same four checks: empty state, pick an image, cancel with no error, double tap opens one picker.
- [ ] Import from **iCloud Drive**. It completes (the security-scoped path).
- [ ] Import a ≥ 200 MB file. It completes and the size matches.
- [ ] **Pick and cancel five times in a row, slowly** (a few seconds in the picker each time). Every attempt
      returns to the gallery. UIKit holds the picker's delegate weakly; a lost reference shows as a picker that
      closes with the button stuck on "Importing…". One good pick proves nothing.
- [ ] **Photo picker, an iCloud photo not on the device.** Turn off "Download and Keep Originals", or pick
      something old from a large library. It completes. Here the system hands back a *copy*, which must land
      in the vault's own scratch so a lock wipes it. Afterwards, with the vault locked,
      `<container>/Documents/vault/tmp` is empty **and** the container's own `tmp` holds nothing of the photo.
- [ ] **Lock during that download.** Lock while the photo is still downloading. After unlocking, both folders
      are still empty — a copy that arrives after the batch ended is released.

### Batch import (both platforms)

Run these with the **photo picker**, then repeat the first two with **Add files** — the two pickers reach the
same queue through different platform APIs.

- [ ] Select **20 photos at once**. All 20 import, the count shown matches, and the gallery has 20 more tiles.
- [ ] Progress shows **both levels**: a file count that advances ("Importing 12 of 20"), and per file either a
      bar that fills once or an indeterminate indicator — never a bar that fills, resets and fills again.
- [ ] Include **one cloud file** (Drive, iCloud Drive). It completes and the batch carries on through it.
- [ ] Include a file you **cannot read**, if you can arrange one. The batch finishes the others and reports how
      many could not be added; it does **not** stop at the failure.
- [ ] "Keep DarkChamber open — locking the vault or leaving the app stops the import." shows for the whole
      import.
- [ ] **Android — take your time.** Browse the photo picker for more than two minutes before confirming a large
      selection. The picker is another activity, so the auto-lock is deferred, with a two-minute limit. Record
      what happens. If the selection is lost and the lock screen shows, the limit fired, and it needs
      re-deciding for multi-select.
- [ ] **Stop mid-batch** while a large video encrypts. It stops within a second or two, not at the end of the
      file. Items already imported stay; `tmp/` is empty.
- [ ] **Lock mid-batch** (Lock, or leave the app). After unlocking, every item imported before the lock is
      there and whole. No half-written item: `objects/` holds only complete `.dchm` files, no catalog row lacks
      its object, and `tmp/` is empty.
- [ ] New tiles arrive **newest first, at the top, and visibly animate in**.
- [ ] Turn on reduced motion (Android: Accessibility → Remove animations; iOS: Accessibility → Motion → Reduce
      Motion), reopen and import. New tiles **fade** in and existing tiles **do not slide**.

### Previews

- [ ] **Android:** import a JPEG, a PNG with transparency and a camera HEIC. Each tile shows the **picture**,
      square-cropped and sharp, not a type badge.
- [ ] **iOS:** the same three. The camera-roll HEIC matters most.
- [ ] **A portrait photo is upright**, not turned ninety degrees (the orientation is in EXIF).
- [ ] **A PDF, a text file and an audio file each show their type badge** and look ordinary — no spinner, no
      broken-image frame, no error tone.
- [ ] **A truncated image imports and shows its badge.** Cut a JPEG in half (`dd` or a text editor) and import
      it. The import **succeeds** — a failed preview never fails an import.
- [ ] **Scroll a grid of 50+ photos**, then check that **no decrypted image reached disk**:

      ```
      adb shell "run-as dev.ehsanfahad.darkchamber find . -type f \
        \( -name '*.jpg' -o -name '*.jpeg' -o -name '*.png' -o -name '*.webp' -o -name '*.heic' \)"
      ```

      No output passes. Keep the double quotes, or the local shell eats the parentheses. Searching `.` covers
      the whole app-private data folder. On iOS, check the container's `Library/Caches` the same way.
- [ ] **Lock with previews on screen**, then unlock. The tiles render again (decrypted again, not left over).

### A file the platform has to fetch

A cloud provider downloads a file before we get a byte, and reports nothing. Drive blocks inside its open until
the whole file is local (four to five minutes for 155 MB on a slow connection). These checks need a **cold**
provider cache: clear the provider app's cache first.

- [ ] **The card says what it waits for.** Import a 100 MB+ file from Drive. While Drive fetches, the card
      reads **"Waiting for the file…"** under the name, with an **indeterminate** bar — no percentage, because
      nothing reports a provider's progress. The app stays responsive, and the label stays for the whole wait.
- [ ] **Stop during the wait really stops.** Tap Stop while "Waiting for the file…" shows. The batch ends
      within a second or two — *not* when the download finishes. The summary reads **"Nothing was added."**,
      the file is in neither the added nor the failed count, and the grid gains nothing.
- [ ] **The download carries on, as expected.** Nothing can cancel another app's transfer; what it hands back
      is discarded. Confirm the app is unaffected — no stall, no tile appearing minutes later.
- [ ] **A second import of the same file is quicker.** Repeat without clearing the cache. The wait is
      **noticeably shorter**, though the label may still show briefly.
- [ ] **A local import names no stage.** Import from Downloads. No line ever appears under the name, and the
      card does not change height. A batch of 25 local photos does not flicker labels.
- [ ] **A big pick starts promptly.** Select 50 files at once and time the gap between the picker closing and
      the first progress. It should be immediate (each file's details are provider calls, kept off the UI
      thread).

> **Not checkable on any device we have.** A provider that *streams* (returns from the open at once and blocks
> on reads) takes the copy-into-scratch path, shown as **"Copying it in…"** with a real bar. Drive caches
> instead, so that stage is covered by unit tests only. Do not record it as passed.

### Deleting the original

Offered only for documents whose provider allows it. "No offer" is the usual result and must look ordinary.

- [ ] **Android, a provider that supports deletion.** Put a file in Downloads and import it with **Add files**.
      The summary offers **Delete original**. Take it: the disclosure says the vault has its own encrypted copy,
      that the app asks the system to delete the original, and that recovery cannot be ruled out. It never says
      "permanently".
- [ ] **The disclosure cannot be dismissed.** Back and tapping outside do nothing. Only its two buttons close it.
- [ ] **Keep it** (**Keep them** for more than one file) leaves the original and the offer in place.
- [ ] **Delete** removes the file from Downloads (check in the Files app), and the summary says how many went.
- [ ] **A Drive file does get the offer** — Drive allows deletion. Do not expect cloud files to lack it.
- [ ] **A provider that does not allow deletion** shows **nothing**: no button, no greyed control, no
      explanation. A photo-picker item never allows it; a read-only document works too.
- [ ] **The photo picker never offers it**, on either platform.
- [ ] **iOS never offers it**, including for iCloud Drive and Files. No copy implies originals can be removed
      on iOS.
- [ ] **Import 20 documents from Downloads and delete every original.** The app stays responsive, and the count
      matches what actually went.

### Persistence

- [ ] Import a file, **kill the app** and relaunch. The gate is locked; after unlocking, the tile is there with
      the same name and size.
- [ ] Lock and unlock: the gallery fills again.

### Plaintext never lands (Android)

- [ ] `adb shell "run-as dev.ehsanfahad.darkchamber find files/vault/objects -type f"` — every path ends in
      `.dchm`.
- [ ] `… cat <one .dchm> | head -c 16 | xxd` starts with `DCHM`, and the file is **not** byte-identical to the
      original.
- [ ] `files/vault/tmp` is empty, and stays empty after a lock.
- [ ] Kill the app mid-import of a large cloud file, relaunch and reach the lock screen. `files/vault/tmp` is
      empty — a cold open purges scratch no lock cleaned.
- [ ] Nothing is in shared storage: no copy under `/sdcard`, and the vault does not appear in the Files or
      gallery apps.

### Screen protection — Android

- [ ] A screenshot of the gallery: the system says the app blocks it, and no image is saved.
- [ ] A screen recording: the app's content does not appear.
- [ ] The app switcher: the DarkChamber card is blank.

### Screen protection — iOS

- [ ] The app switcher: the DarkChamber card is **blurred**, with no names or tiles.
- [ ] Back in the app, the blur is gone and the gallery draws normally.
- [ ] Leave and return several times in a row. The blur comes and goes each time and never sticks.
- [ ] **Expected:** a screenshot on iOS succeeds. iOS has no equivalent of `FLAG_SECURE`
      ([`THREAT_MODEL.md`](../THREAT_MODEL.md)). Confirm no app text promises screenshot protection on iOS.

### Damaged items

Hard to stage on a device; the tests cover the mapping. For the visual check, corrupt one row's `enc_meta` in
a debug build: the tile shows in the danger tone, reads "Can't be verified", still shows its size and date, and
does **not** disappear.

## Record the run

As in [`README.md`](./README.md), with any deviation noted.
