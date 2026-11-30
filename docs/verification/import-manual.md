# Manual verification — file import, gallery, and screen protection

> Scope: the vault gallery and import. Verifies the two platform **file pickers**, the import
> round-trip through a real vault, the **previews** and the offer to **delete the original**, and the
> **screen protection** — the parts the automated tests deliberately cannot reach (a real document
> picker, a real image decoder, a real provider that will or will not delete, a real screenshot
> attempt, a real app-switcher snapshot). Run at release, and whenever the pickers, the import path,
> the thumbnail encoders or the host screen-protection code change.

## What is already automated (run these first)

Everything except platform UI and screen capture is proven by fast tests before you touch a device:

- **`./gradlew :feature:vault:testAndroidHostTest :feature:vault:iosSimulatorArm64Test`** — the
  listing mapping (a damaged item is listed, not dropped), the import use case (cancel is not an
  error, the picked file is closed on every path), the component's state machine including the
  double-tap guard and a failing listing surfacing an error rather than an empty vault, and the
  size/age/badge formatting.
- **`./gradlew :core:vault:testAndroidHostTest :core:vault:iosSimulatorArm64Test`** — the import
  round-trip, and the one-shot-source spill: byte-identical import, no scratch left behind on
  success or failure, no spill when the source re-opens.
- **`./gradlew :app:testAndroidHostTest :app:iosSimulatorArm64Test`** — the unlocked subtree opens on
  the gallery, locking disposes the scope the gallery was built from and empties the decrypted image
  cache, and each platform binds a thumbnail encoder.
- **`./gradlew :konsist:test`** — the security invariants, including that no module imports a
  networking API and that no image loader is built with a disk cache.

The `FilePicker` implementations are **compile-gated only**: a real document picker needs a device.
The thumbnail encoders are platform decoders, so only their sizing arithmetic is unit-tested — what
a real photo actually looks like is checked on a device below.

## Build + install

- **Android:** `./gradlew :androidApp:installFossDebug` (device connected, USB debugging on).
- **iOS:** open `iosApp/` in Xcode, run on the simulator or a device.

Start from a fresh install (or clear app data) so the first run creates a vault.

You will need a throwaway vault passphrase and a handful of files of each kind — images (ideally
covering the EXIF orientation values), video large enough to take a while, a PDF, a text file. How you
keep and load those is your own business; nothing here depends on particular fixtures.

Note that `FLAG_SECURE` is set for the whole app, so **screen captures come back blank**. A view
hierarchy dump (`adb shell uiautomator dump`) reads the tree rather than the pixels and works
regardless, which is usually enough to check a layout — including exact bounds, which the eye cannot
do anyway.

## Checklist

Tick each line. A failure here is a release blocker.

### Import — Android

- [ ] Create a vault, save the recovery key, unlock. The gallery shows the empty state, **not** a
      spinner that never resolves.
- [ ] Tap **Add file**, pick an image. The picker opens; picking returns to the gallery and a tile
      appears with the right name, a readable size and a recent age.
- [ ] Tap **Add file** and press back without choosing. Nothing is imported and **no error banner
      appears** — cancelling is not a failure.
- [ ] Double-tap **Add file** quickly. Exactly one picker opens.
- [ ] Import a large file (≥ 200 MB video). It completes, and the tile's size matches the original.
- [ ] Import a file from a cloud provider (Drive / OneDrive) if one is installed. It completes.
      This exercises the **blocking open**, not the spill: Drive downloads the whole file inside its
      open and then serves re-opens from its cache, so nothing is copied into scratch. See
      "A file the platform has to fetch" below for the checks that matter on this path.
- [ ] After each import, the app-private `tmp/` directory is empty:
      `adb shell "run-as dev.ehsanfahad.darkchamber ls files/vault/tmp"` → no output.

### Import — iOS

- [ ] Same four checks: empty state, pick an image, cancel with no error, double-tap opens one picker.
- [ ] Import a file from **iCloud Drive**. It completes (this exercises the security-scoped path).
- [ ] Import a large file (≥ 200 MB). It completes and the size matches.
- [ ] **Pick and cancel five times in a row, unhurried** (leave the picker open a few seconds each
      time). Every attempt returns to the gallery. The document picker's delegate is held weakly by
      UIKit, so a lost strong reference shows up as a picker that dismisses with the button stuck on
      "Importing…" — and because collection timing varies, a single successful pick does not prove
      the reference is held.
- [ ] **Photo picker, iCloud asset not yet on the device.** Pick a photo the library shows as not
      downloaded (turn off "Download and Keep Originals", or pick something old from a large
      library). It completes. This is the only way to reach the branch where the system hands back a
      *copy* rather than the original, and that copy has to land in the vault's own scratch so a lock
      wipes it. Afterwards, with the vault locked, `<container>/Documents/vault/tmp` is empty **and**
      the container's own `tmp` holds nothing of the photo.
- [ ] **Lock during that same download.** Start the import of a not-yet-downloaded iCloud photo and
      lock the vault while it is still materialising. After unlocking, both directories above are
      still empty — a copy resolved after the batch died is released rather than abandoned.

### Batch import (both platforms)

Run these against the **photo picker** and then repeat the first two against **Add files**, since the
two pickers reach the same queue by different platform APIs.

- [ ] Select **20 photos in one gesture**. All 20 import, the count shown matches what you picked,
      and the gallery holds 20 more tiles when it finishes.
- [ ] The progress reports **both levels**: a file count that advances ("12 of 20"), and for each
      file either a bar that fills once or an indeterminate indicator — never a bar that fills,
      resets and fills again (the container reads each file twice; the UI must not show that twice).
- [ ] Include **one file from a cloud provider** (Drive / iCloud Drive) in a batch. It completes, and
      the batch carries on through it — a file the platform has to fetch holds a batch up without
      failing it. (On Android this is the blocking open rather than the spill; the spill needs a
      provider that streams, which we have none of.)
- [ ] Include a file you have **no permission to read** if you can arrange one. The batch finishes
      the others and reports honestly how many could not be read; it does **not** stop at the failure.
- [ ] The notice **"Keep DarkChamber open — locking the vault or leaving the app stops the import"**
      is visible for the whole import, not just at the start.
- [ ] **Android — take your time choosing.** Open the photo picker and browse for longer than two
      minutes before confirming a large selection. The picker is a separate activity, so the vault's
      auto-lock is deferred rather than skipped while it is up, and that deferral has a two-minute
      watchdog behind it. Record what happens: if the selection is discarded and the app returns to
      the lock screen, that is the watchdog firing, and the grace period needs re-deciding for
      multi-select rather than treating a slow chooser as a stalled one.
- [ ] **Cancel mid-batch** while a large video is encrypting. It stops within a second or two, not
      at the end of that file; already-imported items stay in the gallery; the app-private `tmp/` is
      empty afterwards.
- [ ] **Lock mid-batch** (tap Lock, or background the app). After unlocking, every item imported
      before the lock is present and intact, and there is no half-written item: `objects/` holds only
      complete `.dchm` files, no catalog row lacks a blob, and `tmp/` is empty.
- [ ] New tiles arrive **newest-first, at the top of the grid, and visibly animate in** as each
      import commits — you can tell which tile just landed without counting.
- [ ] Turn on the OS reduced-motion setting (Android: Settings → Accessibility → Remove animations;
      iOS: Settings → Accessibility → Motion → Reduce Motion), reopen the app and import again. New
      tiles **fade** in and the existing tiles **do not slide** — the arrival is still visible, just
      not moving.

### Previews

The encoders are real platform decoders, so what a host test can prove stops at the sizing
arithmetic. Everything below needs a device.

- [ ] **Android — import a photo.** The tile shows the **picture**, square-cropped and sharp, not a
      type badge. Try a JPEG, a PNG with transparency, and a HEIC from the camera.
- [ ] **iOS — the same three.** A HEIC from the camera roll matters most: it is the format the iOS
      decoder is most likely to be handed and the one a shared implementation would get wrong.
- [ ] **A photo shot in portrait is drawn upright**, not rotated ninety degrees. The orientation
      lives in EXIF, and a decoder that ignores it produces a sideways tile.
- [ ] **A PDF, a text file and an audio file each show their type badge** and look entirely ordinary
      beside the pictures — no spinner, no broken-image frame, no error tone. Nothing here is a
      failure.
- [ ] **A truncated or corrupt image imports and shows its badge.** Copy a JPEG, cut it in half with
      a text editor or `dd`, import it. The import **succeeds** — a preview that cannot be made must
      never fail an import.
- [ ] **Scroll a grid of 50+ photos**, then check that **no decrypted image reached disk** — the
      check that would catch an image loader built with its defaults:

      ```
      adb shell "run-as dev.ehsanfahad.darkchamber find . -type f \
        \( -name '*.jpg' -o -name '*.jpeg' -o -name '*.png' -o -name '*.webp' -o -name '*.heic' \)"
      ```

      No output is a pass. **Quote the whole remote command**: without the double quotes the local
      shell eats the parentheses before `adb` sees them and the device reports
      `/system/bin/sh: syntax error: unexpected '('`. Searching `.` — the app's whole data directory
      — rather than naming `files` and `cache` covers any image written anywhere app-private,
      including a directory a future cache picks for itself. On iOS, check the app container's
      `Library/Caches` the same way.
- [ ] **Lock the vault with the grid scrolled and previews on screen**, then unlock. The tiles
      re-render (they are decrypted again, not served from what the lock left behind).

### A file the platform has to fetch

A file stored in a cloud service is downloaded by its provider before a single byte reaches us, and
the provider reports nothing about it. Google Drive blocks inside its open until the whole file has
landed — measured at four to five minutes for 155 MB on a slow connection — so these checks need a
**cold** provider cache, not a file opened a moment ago. Clear the provider app's cache first.

- [ ] **During the download the card says what it is waiting for.** Import a large file (100 MB+)
      from Drive. While the provider is fetching, the card reads **"Waiting for the file…"** under the
      file name, with an **indeterminate** bar — no percentage, because there is no number to show:
      nothing in the platform reports a provider's download progress. The app stays responsive
      throughout, and the label persists for the whole wait rather than flashing once.
- [ ] **Stopping during that wait actually stops.** Tap **Stop** while "Waiting for the file…" is on
      screen. The batch ends within a second or two — *not* when the download finishes — and the
      summary reads **"Nothing was added."**, with the file in neither the imported nor the failed
      list. The grid gains nothing. This is the check this whole area exists for: before it, the
      batch sat through the rest of the download with the Stop button already pressed.
- [ ] **The download carries on anyway, and that is expected.** Nothing can call off a transfer
      running in another app's process. Watch the provider's own notification if it shows one: it
      finishes. What we hand back is discarded. Confirm only that the app is unaffected — no stall,
      no late tile appearing minutes later.
- [ ] **A second import of the same file is quicker.** Repeat the import without clearing the cache.
      The wait is **noticeably shorter**, but the label may still appear briefly — a provider
      re-serves through its own machinery even when the bytes are already local, which takes longer
      than the moment a local file needs. Do **not** expect the label to be absent; expect it to be
      short.
- [ ] **A local import names no stage at all.** Import a file from Downloads. There is **no** line
      under the file name at any point, and the card does not change height: both unmeasurable stages
      pass far quicker than the delay before either is worth mentioning, and the encrypt is
      deliberately unlabelled because the heading already says which file of how many. A batch of
      twenty-five local photos must not flicker labels.
- [ ] **A big pick starts promptly.** Select fifty files in one gesture and time the gap between the
      picker closing and the first progress appearing. It should be immediate. The file details each
      one reports — name, type, size, whether its original can be deleted — are provider round-trips,
      and they are read off the thread that draws the screen; if that regresses, fifty files means a
      hundred and fifty blocking calls on the UI thread before anything is drawn.

> **One shape of provider cannot be checked here, by anyone.** A provider that *streams* — returning
> from the open at once and blocking on the reads instead — takes the copy-into-scratch path, and its
> whole transfer is counted as a **"Copying it in…"** stage with a real bar. No provider we can reach
> behaves that way: Drive caches. That stage therefore ships covered by unit tests against a
> one-shot fake and **by no device walk at all**. Stated so nobody records it as passed.

### Deleting the original

Offered for documents whose provider allows it, and for nothing else. "No offer" is the ordinary
result — make sure it looks ordinary.

- [ ] **Android, a provider that supports deletion.** Put a file in **Downloads**, import it through
      **Add files**, and the summary offers to delete the original. Take the offer: the disclosure
      appears, and it says the vault has its own encrypted copy, that the app asks the system to
      delete the original, and that recovery cannot be ruled out. It never says "permanently".
- [ ] **The disclosure cannot be dismissed.** Press back, and tap outside it. It stays. Only the two
      buttons close it.
- [ ] **Keep it** (**Keep them** when more than one file was imported) leaves both the original and the
      offer in place.
- [ ] **Delete** removes the file from Downloads (check in the Files app) and the summary reports how
      many went.
- [ ] **A cloud document may well offer it.** Google Drive advertises deletion, so importing a Drive
      file **does** produce the offer — this was assumed otherwise until a device run showed
      otherwise, so do not treat its absence as the expected result for cloud files.
- [ ] **A provider that does not support deletion** offers **nothing at all**: no button, no
      greyed-out control, no explanation. Easiest to arrange with a photo-picker item, which never
      supports it; a read-only document works too if you can find one.
- [ ] **The photo picker never offers it**, on either platform, however the photo was added.
- [ ] **iOS offers it for nothing**, including documents from iCloud Drive and Files. Confirm no copy
      anywhere in the app implies that originals can be removed on iOS.
- [ ] **Import 20 documents from Downloads and delete all the originals.** The app stays responsive
      while the deletions run, and the count reported matches what actually disappeared.

### Persistence

- [ ] Import a file, then **kill the app** (swipe away / stop from Xcode) and relaunch. The gate
      shows Locked; after unlocking, the imported tile is still there with the same name and size.
- [ ] Lock manually, unlock again: the gallery repopulates.

### Plaintext never lands (Android)

- [ ] After importing, the object store holds only `.dchm` files:
      `adb shell "run-as dev.ehsanfahad.darkchamber find files/vault/objects -type f"` — every path
      ends in `.dchm`.
- [ ] Dump one and confirm it is not the original: `... cat <one .dchm> | head -c 16 | xxd` starts
      with the `DCHM` magic, and the file is **not** byte-identical to the imported original.
- [ ] `files/vault/tmp` is empty, and stays empty after a lock.
- [ ] Kill the app mid-import of a large cloud-provider file (the spill path), then relaunch and
      reach the lock screen. `files/vault/tmp` is empty again — a cold open purges scratch that no
      lock was ever there to clean up.
- [ ] Nothing appears in shared storage: the imported file has **not** been copied anywhere under
      `/sdcard`, and the vault does not appear in the system Files app or the gallery app.

### Screen protection — Android

- [ ] Attempt a screenshot on the gallery. The system reports it is blocked by the app, and no image
      is saved.
- [ ] Start a screen recording. The app's content does not appear in the recording.
- [ ] Open the app switcher. The DarkChamber card is blank, showing no vault content.

### Screen protection — iOS

- [ ] Open the app switcher. The DarkChamber card is **blurred**, showing no filenames or tiles.
- [ ] Return to the app. The blur is removed and the gallery renders normally.
- [ ] Background and foreground the app several times in a row. The blur is added and removed each
      time, and never gets stuck on screen.
- [ ] **Expected, not a bug:** a screenshot on iOS still succeeds and captures the screen. iOS has no
      `FLAG_SECURE` equivalent — `docs/THREAT_MODEL.md` states this, and no UI copy claims otherwise.
      Confirm no in-app text promises screenshot protection on iOS.

### Damaged items

Hard to stage on a device; the automated tests cover the mapping. If you want the visual check, use a
debug build to corrupt one row's `enc_meta` and confirm the tile renders in the danger tone reading
"Can't be verified", still shows its size and date, and does **not** silently disappear.

## Record the run

Note the date, the OS versions, the devices, and any deviation, in the release checklist entry for
the build being verified.
