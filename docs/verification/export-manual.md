# Manual verification — export and metadata scrubbing

> Scope: exporting one item from the viewer and a selection from the gallery to a place the user picks,
> with location and camera details removed on the way. Verifies what only real devices, real pickers
> and real files can show: that a cleaned file **still opens, upright and in the right colours**, that
> the removed fields are really gone when read by a tool that is not ours, that **nothing is left
> behind** in the destination after a lock, a stop or a failure, and that a large export runs in
> constant memory with the screen kept on. Run at release, and whenever the scrubber, the export
> dialog, the pickers or the destinations change.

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
8. **No new permission.** The release APKs of both flavours ask for nothing they did not before
   export existed — the pickers need none.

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
  in the export's own files.

What remains needs devices: real pickers and providers, real files read by `exiftool` and opened in the
platform's apps, a real lock, and memory measured on a phone.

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

Tick each line. A failure in A, C, D or G is release-blocking.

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
- [ ] `aapt2 dump badging` on both flavours' release APKs: the permission list is unchanged.
- [ ] At the largest font size, every line of the dialog is reachable by scrolling and the buttons stay
      on screen.
- [ ] With a screen reader on, the switch, the Found list, the choice and the progress are each read
      with their state.

## Sign-off

Record device models + OS versions, date, and the app version (`:androidApp:printVersion`). Any failure
in A, C, D or G is release-blocking; the rest are correctness or UX bugs to fix before release.
