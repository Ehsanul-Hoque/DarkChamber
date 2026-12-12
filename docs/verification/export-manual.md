# Manual verification — export, share and metadata scrubbing

> Scope: exporting one item from the viewer and a selection from the gallery to a place the user picks,
> with location and camera details removed on the way — and sharing or opening them in another app
> through short-lived cleaned copies. Verifies what only real devices, real pickers, real receiving
> apps and real files can show: that a cleaned file **still opens, upright and in the right colours**,
> that the removed fields are really gone when read by a tool that is not ours, that **nothing is left
> behind** in the destination after a lock, a stop or a failure, that a large export runs in constant
> memory with the screen kept on, and that **a share's copies go when they should** — at the pick's
> deadline, on Delete now, at the next start — and never before the app picked has read them. Run at
> release, and whenever the scrubber, the export dialog, the pickers, the destinations, the share sheets
> or the shared copies' keeper change.

## What must be true

These are the properties, independent of how they are checked. A build that fails any of them is not
releasable.

1. **Nothing leaves without the dialog.** A file reaches shared storage only after the export dialog
   and the platform's picker, and only to the place picked. The dialog says the file leaves the vault,
   is not encrypted there, that anything that can open that place can open it, and that names are not
   changed (`docs/THREAT_MODEL.md` out-of-scope item 16).
2. **Cleaning removes what it says, and the file still works.** With the switch on, an exported JPEG,
   PNG, HEIC, MP4, MOV or M4A carries no location, camera make, model or serial, owner, capture or
   creation date, software name, or (for a JPEG) secondary image — and opens in the platform's own
   viewer or player upright, in the same colours, playing for its whole length.
3. **No supported file leaves uncleaned by accident.** A file that could not be cleaned is skipped
   unless "Export them as stored" was chosen; with the switch off, files leave as stored and the dialog
   said the details go with them. Formats that are never cleaned (PDF, WebP, AVIF, Office and the rest)
   are named in the dialog as leaving as stored.
4. **No half-written file is left.** A lock, a stop or a failure while a file is written deletes that
   file from the destination; files already finished stay, complete. A file that fails its integrity
   check is not left either.
5. **A lock is told afterwards, by number only.** After a lock during an export, the next unlocked
   screen reports how many files were not finished — never a name.
6. **Constant memory, screen kept on.** A file of a gigabyte or more exports without the app's memory
   growing with it, and the screen does not sleep while it writes (a sleeping screen locks the vault
   and stops the export).
7. **The copy promises no more than the scrub does.** No line says all metadata, anonymous,
   untraceable, safe, private, secure, erased or wiped; none implies the picture, the name or the size
   is cleaned.
8. **One permission, for one notification.** Export asks for none — the pickers need none. Share adds
   exactly one, `POST_NOTIFICATIONS`, asked on Android 13 and later before a share and optional; the
   deletion's alarm needs none. The release APKs of both flavours ask for nothing else.
9. **A share hands over nothing it did not finish, and keeps nothing nobody took.** The copies are
   written in full before any app is offered them; a lock, a stop or a failure while writing, no app
   picked, or a lock before the pick deletes every copy of that share, and nothing is handed over.
10. **Only the app picked can read a copy, and only that copy.** The copy reaches the app through a
    read-only grant for that hand-off; nothing else of the vault folder is reachable through the app's
    file provider. Picking an app locks the vault.
11. **The copies go when the dialog said, never sooner than the app picked needs.** On Android, about the
    chosen time after the pick — later only if Android holds the app back, and at the latest at the next
    start; on iOS as the share sheet closes. Delete now deletes them at once, locked or not. A lock, an
    unlock and a process started to serve the app picked delete nothing still inside its deadline.
12. **Nothing shows what was shared.** The countdown band and the notification name no file, type or
    count, and nothing is logged about a share's files, folders or the app picked.

## What is already automated (run these first)

- **`./gradlew :core:scrub:testAndroidHostTest :core:scrub:iosSimulatorArm64Test`** — recognition by
  bytes, each format's keep and drop lists against tool-made fixtures, orientation rewritten alone, the
  in-place cleaners keeping every size, timed metadata tracks and unknown blocks refused, the limits on
  hostile input, and the streaming sink refusing a short file.
- **`./gradlew :core:vault:testAndroidHostTest`** — a whole-file read stops on a lock between chunks and
  lets the item's key go.
- **`./gradlew :feature:vault:testAndroidHostTest :feature:vault:iosSimulatorArm64Test`** — planning,
  the skip / as-stored choices, the write's every outcome (verified, couldn't verify, out of space,
  couldn't export, not finished) with the partial file deleted, a stop and a lock mid-file, the dialog's
  states and its copy (every absence above, over every branch), the screen held only while writing.
- **`./gradlew :app:testAndroidHostTest`** — the host hands both screens the picker, the record and the
  screen controls; an export through a real vault, and a real lock reaching the next unlock's report.
- **`./gradlew :konsist:test`** — the save and folder pickers and the writes into a picked place stay
  in the export's own files; handing a file to another app stays in the two share sheets, background
  work in the deletion's alarm, notifications in the shared copies' notice and creating a copy in the
  share's destination; the file provider serves `shared/` alone; the manifest asks only for
  allowlisted permissions.
- **`./gradlew :core:storage:testAndroidHostTest :core:storage:iosSimulatorArm64Test`** — the shared
  copies' area: names kept inside their folders, the deadline written atomically, the start-up rule
  (past, missing, garbled or too far ahead → deleted), `purgeTmp` leaving it alone, the free-space check.
- **Share, in `:feature:vault` and `:app`** — all or nothing under every failure, the pick locking the
  vault, a pick after a lock handing nothing over, the later of two deadlines, Delete now, the deletion
  at the deadline, the alarm's steps, the notification's words, iOS's sheet ending the share.

What remains needs devices: real pickers, providers and receiving apps, real files read by `exiftool`
and opened in the platform's apps, a real lock, alarms on phones that hold apps back, and memory measured
on a phone.

## Build + install

- **Android:** `./gradlew :androidApp:installFossDebug` on each test device.
- **iOS:** open `iosApp/` in Xcode, run on a device where one is available (the folder picker and the
  security-scoped write have not run on an iPhone until this is done).

You will need a throwaway vault and a set of files of each kind — tool-made ones whose fields you know
(`exiftool` can write GPS, make, model, serial, dates and comments into a JPEG, PNG, HEIC and MP4), a
real phone photo and clip with location, a progressive JPEG, a JPEG with a secondary image (an HDR or
motion photo), a PNG with an `eXIf` orientation, a portrait HEIC, a rotated video, a PDF and a WebP —
plus one video over a gigabyte. Export each into a folder of its own, so the check of what is there
afterwards cannot be confused by older files.

## Checklist

Tick each line. A failure in A, C, D, G, H, I or J is release-blocking.

### A. Cleaning removes the fields (property 2)

- [ ] For each of JPEG, PNG, HEIC, MP4, MOV and M4A, export with the switch on, copy the result off the
      device and run `exiftool -a -G1` on it beside the original. Location, make, model, serial, owner,
      dates, software and comments are gone; for the JPEG with a secondary image, nothing follows the
      main image (`exiftool` lists no MPF image and the file ends at the main image's end).
- [ ] `exiftool -validate -warning` on each cleaned file reports no new error against the original.
- [ ] The dialog's Found list named the kinds of detail each file actually had — compare with the
      original's listing — and "Nothing found" for a file with none.

### B. The files still work (property 2)

- [ ] Each cleaned photo opens in the platform's gallery upright (the portrait HEIC and the `eXIf` PNG
      included) and in the same colours as the original side by side; a wide-gamut photo keeps its
      colours. A JPEG that was an HDR photo opens in standard range — expected, the gain map is removed.
- [ ] Each cleaned video and audio file plays from start to end in the platform's player, a rotated
      video the right way up, with its sound.

### C. Nothing leaves uncleaned by accident (property 3)

- [ ] A PDF and a WebP in a selection: the dialog says those files leave as they are stored, before
      Save to…; they arrive byte for byte equal to what was imported. On some Android versions the
      system picker blanks location values in the copy it hands the app at import, so the vault's copy
      can differ from the file on the device in those bytes only — compare with that in mind.
- [ ] A file that couldn't be cleaned (a damaged copy of a photo, or a video with a timed metadata
      track if one is available): the dialog counts it, Skip is chosen by default and it is not written;
      choosing Export them as stored writes it unchanged.
- [ ] If one is available, a Samsung motion photo saved as HEIC (its video sits in a block of its own
      after the picture): the dialog counts it as couldn't be cleaned, never as cleaned.
- [ ] Photos and videos from each device's own camera app are cleaned, not counted as couldn't be
      cleaned — a block the scrubber does not know refuses the whole file. The expected exception: a
      camera that writes a timed metadata track into its videos (Pixel phones do) — those videos count
      as couldn't be cleaned. Confirm the track is the reason (`ffprobe` lists a `data` stream) rather
      than accepting the count.
- [ ] With the switch off, the dialog says the details go with the files, and the exported files keep
      every field.

### D. Nothing half-written is left (property 4)

- [ ] **Stop:** start exporting several large files, press Stop and confirm. The file being written is
      not in the folder (list it with a file manager or `adb shell ls`); the ones finished before it are,
      complete. The result counts it as not finished.
- [ ] **Lock:** start exporting several large files and leave the app (Home). After unlocking again the
      screen reports the files not finished, by number; the folder holds only complete files.
- [ ] **Integrity:** in a throwaway vault, change one byte of one item's encrypted object, then export
      it. Nothing of it is left in the folder, and the result counts it as couldn't be verified.
- [ ] **Full destination:** export to a place with too little space (a nearly full card or a small
      provider). The partial file is gone and the result says there was not enough space.

### E. Where it goes

- [ ] **Android, one item:** the system's save dialog shows the item's own name and type; it can be
      edited; saving into Download's root works.
- [ ] **Android, several:** the folder picker; files are created there under their own names, and a
      name already present gets the provider's own variant rather than overwriting.
- [ ] **iOS, one or several:** the folder picker; a name already present gets " (1)" before the
      extension; nothing is written outside the folder picked.
- [ ] Cancelling either picker returns to the dialog as it was.

### F. Large files and the screen (property 6)

- [ ] Export the video over a gigabyte. The app's memory stays flat across the export (compare before,
      midway and at the end), and the result is complete and plays.
- [ ] With the screen timeout at its shortest, the screen stays on for the whole export and sleeps on
      its normal timer after the result is shown.

### G. Words, permissions, accessibility (properties 1, 7, 8)

- [ ] Read every line of the dialog, the progress, the stop question and the result, for one file and
      for several: none says or implies any of the words in property 7, and each says what property 1
      requires.
- [ ] `aapt2 dump badging` on both flavours' release APKs: against the previous release, the only new
      permission is `POST_NOTIFICATIONS` (property 8).
- [ ] At the largest font size, every line of the dialog is reachable by scrolling and the buttons stay
      on screen.
- [ ] With a screen reader on, the switch, the Found list, the choice and the progress are each read
      with their state.

### H. Share and Open in… — the hand-off (properties 9, 10)

To see the copies, list the app's own folder while you go (a debug build:
`adb shell run-as <package> ls -R files/vault/shared`). Send only to yourself.

- [ ] Share one file and several, of each kind, to a mail app, a cloud drive, a chat app and a files
      app. Each receives cleaned files under the items' own names; read one received photo and video
      with `exiftool` against a Save to… of the same item — the same fields gone.
- [ ] Open in… a document, a PDF and an archive, from the export dialog and from the viewer's page for
      a file it cannot show: an app that opens that type shows it; changes made there do not appear in
      the vault.
- [ ] Picking an app locks the vault — in split-screen and in a floating window too.
- [ ] Back out of the chooser (or cancel the share sheet): the result says nothing was shared, the vault
      stays open, and the copies' folder is empty.
- [ ] With the chooser up, rotate the phone, switch dark mode, and (in split-screen) resize the split —
      then pick an app: it receives the copies and the vault locks. Each again, then back out: nothing
      shared, copies deleted.
- [ ] Go Home with the chooser up. Where the chooser closes as the app leaves the screen (the system's
      choosers did on every phone tried), that reads as backing out: nothing is shared, the copies are
      deleted and the vault locks at once — coming back shows the lock screen. Where a chooser stays
      open (an app's own full-screen one), it counts as a hand-off the app started: the vault locks when
      the abandoned hand-off's watchdog runs out (2 minutes), and the copies are deleted then.
- [ ] Turn the screen off with the chooser still showing (the power button): the vault locks and the
      copies are deleted at once. Wake the phone and pick an app from the chooser if it is still there:
      it gets nothing — some apps say the file could not be opened, some report a save that wrote
      nothing; nothing new appears where it saves.
- [ ] With an import or export picker up, turn the screen off: the vault locks at once. Go Home with a
      picker up instead: the vault stays open until you come back or the 2-minute watchdog runs out.
- [ ] Lock while writing a large share: no copies remain; the next unlock says the vault locked before
      the share finished and nothing was handed to another app — with no count and no name.
- [ ] Not enough free space for the copies: the dialog says so and writes nothing.
- [ ] **iOS:** the share sheet offers the copies and the apps that open the one file; completing locks
      the vault; the copies are gone as the sheet closes, picked or not.

### I. Share — the copies' lifetime (property 11)

- [ ] **Android:** unlock and lock again inside the deadline: the copies stay. Let the deadline pass with
      the app open: they go within seconds, and the band goes.
- [ ] Leave the app before the deadline, and kill its process: the copies are gone shortly after the
      deadline (record how late, on each phone); the next start deletes any still there.
- [ ] A receiver reading a copy after the app's process was killed starts the app to serve it and gets
      the file; the copies stay until their deadline.
- [ ] Force-stop the app, or restart the phone, before the deadline: the next start after the deadline
      deletes the copies.
- [ ] A second share with a longer time moves the deadline out; one with a shorter time does not
      shorten it. While the first share's copies are kept, the second's dialog says the copies shared
      earlier are kept until the later of the two times; with none kept, it does not.
- [ ] A second share started while the first's copies are kept, and left writing or in the chooser past
      the first's deadline: the first's copies go at their deadline, the second's stay, and picking an app
      hands them over.
- [ ] Delete now, from the band while unlocked, while locked, and from the notification: the copies go
      at once.

### J. Share — what shows (properties 8, 12)

- [ ] The band at the top of every screen, the lock screen included, says how long is left in whole
      minutes, and names nothing; it sits clear of the camera's and the viewer's controls.
- [ ] **Android 13+:** the first share asks for notifications just before the chooser. Allowed: the
      notification says when the copies are deleted, shows on the lock screen naming nothing, offers
      Delete now, and goes when they do. Refused: no notification, and sharing works the same.
- [ ] The app's log during a share names no file, folder or app.
- [ ] At the largest font size the share's part of the dialog (the time choice, the notes) scrolls,
      and the stacked buttons stay on screen; a screen reader reads the time choice with its state and
      the band with Delete now.

## Sign-off

Record device models + OS versions, date, and the app version (`:androidApp:printVersion`). Any failure
in A, C, D, G, H, I or J is release-blocking; the rest are correctness or UX bugs to fix before release.
