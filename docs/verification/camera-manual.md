# Manual verification — the private camera (photos and video)

> Scope: the in-app camera — opening it from a listing, taking photos and recording videos, where they land
> and what the bar counts, the permission and availability states, and closing, leaving or locking with
> captures still saving. Checks what only a real camera, photo library and screen show: **a capture never
> reaches shared storage**, **a video's one scratch file is gone however recording ends**, a capture has **no
> location** and is **upright**, and the camera is **released** whenever its screen is not in front. Run at
> release, and whenever the capture path, the save queue, the video lane, the platform camera code or the
> manifest changes. Setup and sign-off: [`README.md`](./README.md).

## What must be true

A build that fails any of these is not releasable.

1. **A shot never reaches shared storage.** After a shot or a burst there is no new item in the photo library,
   `DCIM` or any folder another app can read. The vault's scratch folder is empty too: a photo goes from
   memory into the encrypted object with no file on the way.
2. **A stored shot has no location.** The app holds no location permission. Orientation is present; GPS is not.
3. **A stored shot is upright** — at each of the four ways to hold the phone, on each lens. The orientation is
   written into the photo before it is encrypted; no pixel is re-encoded.
4. **Nothing on the camera screen leaves as an image on Android.** Screenshot blocking and the app-switcher
   protection cover the viewfinder and the last-shot tile. iOS cannot block screenshots
   ([`THREAT_MODEL.md`](../THREAT_MODEL.md)); there only the app-switcher snapshot is covered.
5. **The camera is released whenever its screen is not in front.** The camera indicator goes off on close, on
   leaving the app and on lock.
6. **Asking for the camera does not lock the vault.** The permission prompt is not a trip to the background.
7. **A photo lands where the camera was opened, and the count follows.** From an album, into it; from the whole
   vault or Unfiled, into no album. The bar's count ticks only once the photo is in.
8. **A lock never waits for a save, and leaves no half of one.** Photos still saving at a lock are abandoned:
   no partial item, no orphan object, nothing in scratch. Closing the camera is **not** a lock — a photo taken
   just before closing is saved.
9. **The screen claims nothing it cannot keep.** No copy says the camera is silent (some regions force a
   shutter sound on iOS), that photos never leave the vault (they can be exported), that a shot's memory is
   wiped (the platform's buffers are not the app's to clear), or that a video never touches storage (it passes
   through one scratch file).
10. **The app installs and works with no camera or no microphone.** Both are declared not required. Without a
    camera the screen says it is not available; without a microphone videos record without sound.
11. **A video's plaintext lives in one app-private scratch file, only as long as it must.** While a clip records
    and encrypts there is exactly one file in scratch and none anywhere another app can read. It is gone once
    the clip is saved, fails, is too short or is abandoned by a lock; after a crash or forced stop, at the next
    launch. No video reaches the media store or photo library.
12. **A recording is never lost silently, and never kept broken.** A kept clip is whole and plays. One not kept
    is reported — on the camera screen while open, otherwise on the next unlocked screen — with the reason the
    app actually knows.
13. **Closing the camera finishes the recording.** Back or ✕ while recording keeps the clip whole; the camera
    is released after that.
14. **Space is checked before it runs out.** Too little free space refuses to start and says so. A recording
    that reaches its limit stops, is kept and says why. If something else fills the phone meanwhile, the clip
    is reported as not saved for lack of space — never left in scratch.
15. **Sound only when allowed.** With the microphone refused, or sound off, a clip has no audio track, and the
    screen shows it is recording without sound.
16. **The viewfinder shows exactly the frame saved** — 4:3 for a photo, 16:9 for a video, nothing cropped. The
    screen stays upright as the phone turns, its icons turn, and every capture is stored as the scene was held.
17. **The camera draws edge to edge without hiding anything.** Only the black and the viewfinder sit under the
    system bars, with gesture or button navigation.
18. **A video's preview is upright and costs no file.** Recorded and imported clips get a frame from about a
    second in, upright, and making it writes nothing outside scratch.

## What is already automated (run these first)

- **`./gradlew :core:db:testAndroidHostTest :core:vault:testAndroidHostTest`** — filtered counts for the whole
  vault, Unfiled and one album, re-emitting as items move; a count opens nothing; an import from a reopenable
  source never spills to scratch.
- **`./gradlew :feature:camera:testAndroidHostTest :feature:camera:iosSimulatorArm64Test`**:
  - Photos: the orientation patch against tool-made fixtures (tag rewritten in place, a block inserted where
    there is none, malformed input left alone); the save path's arguments and its arrays zeroed after success,
    failure and a lock; the queue's order, bound and failures; every permission, availability and failure
    state's decision and words; the lifecycle (open only while started, asked once, released on stop and
    destroy, a photo saved after close); against a real vault, filing in the album, the count rising, and a
    lock mid-queue leaving no item, object or scratch file.
  - Video: the recording handle's one-end rule; the size limit and floor from free space, refusing when it is
    unknown; one clip at a time, its file deleted on every exit (a lock mid-encrypt, a disk filled mid-save, an
    album deleted mid-save → saved unfiled, a crash then the launch purge), against a real vault; the recorder's
    close waiting for the finish and abandoning on timeout; every recording state's decision and words.
- **`./gradlew :feature:vault:testAndroidHostTest`** — when the gallery offers the camera button; a tap after
  the bar changed opens nothing.
- **`./gradlew :app:testAndroidHostTest :app:iosSimulatorArm64Test`**:
  - Each listing opens the camera on itself; a double tap opens one camera; closing returns to the same
    listing; a lock releases the camera; closing with a save in flight lets it finish; the platform rules
    (permission, availability, rotation, flash, the JPEG copy); each platform binds a real camera.
  - Video: a lock while recording, mid-encrypt and with photos held, through the real teardown, reaching the
    not-saved notice with the right counts; the platform rules (each recorder's end, the microphone permission,
    the tilt, qualities per lens, capture shape per mode); the preview reader's random reads and which frame is
    taken. The iOS frame grabber runs over real clips on the simulator.
- **`./gradlew :konsist:test`** — the security invariants.
- **Video previews on an Android device** — `VideoThumbnailInstrumentedTest`, over clips made by ffmpeg.
  Install the app and its test APK with `adb install -r`, then run **only that class**:
  `adb shell am instrument -w -e class dev.ehsanfahad.darkchamber.VideoThumbnailInstrumentedTest
  dev.ehsanfahad.darkchamber.test/androidx.test.runner.AndroidJUnitRunner`
  (not the Gradle task — see [`README.md`](./README.md)).

## Before you start

Run on a **device**; the simulator has no camera and can only show "not available". You need an unlocked vault
with at least one album. The viewfinder's picture can only be judged by eye; a view dump gives layout, bounds
and words.

## Checklist

A failure in A, B, E, F, I or J is release-blocking.

### A. Nothing reaches shared storage (property 1) — Android

- [ ] Before shooting, record the media store's image count
      (`adb shell content query --uri content://media/external/images/media --projection _id | wc -l`) and
      list `DCIM`. Take one photo, then a burst of ten. Both are unchanged.
- [ ] After the burst, scratch is empty
      (`adb shell run-as dev.ehsanfahad.darkchamber find files/vault/tmp -type f` prints nothing).
- [ ] The object count and the thumbnail count each rose by exactly the number of photos
      (`run-as … find files/vault/objects -type f | wc -l`, the same for `thumbs`).
- [ ] No photo in Google Photos or any gallery app after the session.

### B. No location, and the right orientation (properties 2 and 3) — Android

Export the shots with **Remove location and camera details** turned **off**, so they leave as stored, and read
them with `exiftool -a -G1` off the device ([`export-manual.md`](./export-manual.md)).

- [ ] Every shot has **no GPS** fields.
- [ ] Every shot has an orientation value. Record **which case the device lands in**: the camera's own EXIF
      with its tag rewritten; no camera EXIF (a block with only the orientation, inserted); or camera EXIF
      without the tag (left as it is — that shows sideways and must be fixed before release).
- [ ] Take one photo upright, one turned left, one turned right and one upside down, **on each lens**. Open
      each in the viewer: all upright.

### C. The controls

- [ ] Flip switches to the front lens and back; the viewfinder follows. On a one-lens device there is no flip
      control and the shutter has not moved.
- [ ] Flash cycles off → auto → on → off; the mark and its spoken name follow. On a lens with no flash, there is
      no flash control.
- [ ] Tap the viewfinder: a focus mark appears **under the finger**, near the edges too, and the picture
      refocuses there.
- [ ] Pinch zooms in and out, stopping at the lens's limits.
- [ ] A shot darkens the viewfinder briefly (a cut, not a fade, with reduced motion on), and the shutter's iris
      blinks.
- [ ] With the ringer on, a shot makes **no shutter sound** where none is required. Where the platform says
      one is required (Japan and Korea, for example), each shot plays the system click.
- [ ] Before the first shot the tile is a plain placeholder; after it, it shows that photo. Touching it does
      nothing — no ripple, highlight or screen. A screen reader reads "Nothing taken yet", then "Last photo
      saved".

### D. Where photos land (property 7)

- [ ] From the whole vault: the bar reads "All items" with the vault's count. A shot raises it by one, and the
      photo is in no album.
- [ ] From Unfiled: the bar reads "Unfiled"; a shot raises that count and is unfiled.
- [ ] From an album: the bar reads its name; a shot raises **that album's** count, and the photo is in it after
      closing.
- [ ] A long album name ends in an ellipsis and does not push the count off the bar.
- [ ] With the camera open on an album, delete that album from elsewhere if you can. The camera says the album
      isn't in the vault any more and photos already saved are under Unfiled, and the shutter is disabled.
- [ ] Closing returns to the listing the camera was opened from, with the vault's bar back.

### E. Release and the lock (properties 5, 6 and 8)

- [ ] On a fresh install, open the camera: the system prompt appears. The vault stays unlocked meanwhile (on
      Android the app is paused, not stopped); allowing shows the viewfinder without leaving the camera.
- [ ] Deny once: the screen says the camera is needed and offers **Allow**, which asks again. Deny again (with
      "don't ask again" where offered): the screen says access is off and offers **Open settings**, which goes
      to system settings — and the vault locks while you are there, as the screen said.
- [ ] The camera indicator is on while the viewfinder shows, and **off** after close, Home and lock
      (`adb shell dumpsys media.camera` lists no client for the app).
- [ ] **Lock mid-burst:** take a burst and press power before it finishes. After unlocking, every photo is whole,
      the object and row counts agree, and scratch is empty. Some of the burst may be missing; none is broken.
- [ ] **Close mid-save:** take a photo and close at once. The photo is in the listing.
- [ ] With another app using the camera, open ours: it says the camera is in use by another app. Any other
      unavailability says only that the camera isn't available right now — never a cause it was not told.

### F. Nothing leaves as an image (property 4)

- [ ] A screenshot and a screen recording of the camera screen are **black**, viewfinder and tile included. If
      you need frames for anything else, use a separate build with the flag removed, then reinstall the real
      build and check it is black again.
- [ ] The app-switcher card shows no viewfinder and no tile.

### G. The copy (property 9)

- [ ] Read every string on the camera screen and the gallery's camera button: bar, count, messages,
      explainers and every spoken description. None says silent, never leaves, private forever, wiped, erased or
      secure deletion, or names a cause it was not told. The gallery's button is spoken as "Open camera", not
      as taking a photo.

### H. A device without a camera (property 10)

- [ ] `aapt2 dump badging` on the release APKs lists both camera features as **not required**, and the
      permissions are exactly those in `config/permissions-allowlist.txt` — no network state, no location.
- [ ] On a camera-less device or emulator, the app installs, the vault works, and the camera screen says the
      camera isn't available right now.

### I. A video's scratch file (properties 11 and 1) — Android

Watch scratch throughout: `adb shell run-as dev.ehsanfahad.darkchamber ls -l files/vault/tmp`.

- [ ] While recording, exactly one file is there, readable by the app alone. It is gone within moments of the
      clip being saved.
- [ ] Lock mid-recording (Home or power): the file is gone. Record again, stop, and lock while the clip saves:
      the file is gone, and after unlocking neither the clip nor anything half-written is in the vault.
- [ ] Lock within the first second of a recording, five times: each time the file is gone a few seconds later.
      (The platform may create it after the lock's delete; the camera deletes it again when the platform lets
      go.)
- [ ] Kill the app mid-recording (`adb shell am kill dev.ehsanfahad.darkchamber` after Home, or
      `am force-stop`): the file stays until the next launch, and is gone once the app starts — with no partial
      item in the vault.
- [ ] Before and after the session, count the system's videos
      (`adb shell content query --uri content://media/external/video/media --projection _id | wc -l`) and list
      `DCIM`: unchanged.
- [ ] The system log shows no path or file name of a recording
      (`adb logcat -d | grep -i -e vault/tmp -e scratch` prints nothing from the app).

### J. How a recording ends (properties 12 and 13) — Android

- [ ] Stop a recording: the clip is in the listing, the count rose by one, the tile reads "Last video saved",
      and the clip has its preview.
- [ ] Press back, and separately ✕, while recording: the clip is kept whole, and the camera indicator goes off
      only after (`adb shell dumpsys media.camera`). Also back within a fraction of a second of starting.
- [ ] Stop right after starting: either a short clip is kept with its preview, or "Too short to save" shows and
      scratch is empty — never a broken item.
- [ ] Lock mid-recording with photos still saving, then unlock: one notice says how many photos and videos
      weren't saved because the vault locked. Lock and unlock again without dismissing it: it is still there with
      the same counts. Dismiss it: it does not come back.
- [ ] Close the camera while a long clip saves, then delete its album from the gallery: the clip lands in
      Unfiled, and a line says so.
- [ ] Record three 4K clips of three to five minutes on the back lens, and one HD clip: all record, save and
      land, with no crash and no "not responding". Record bytes per minute, time to encrypt a gigabyte, and the
      app's peak memory while encrypting.

### K. Space (property 14) — Android

Fill the phone with a throwaway file to set the free space; remove it afterwards.

- [ ] Just above the floor: starting is refused with "Not enough space to record."
- [ ] Room for about a minute of HD: recording stops by itself, the clip is kept, the screen says "Recording
      stopped — not enough space for a longer clip.", and the space-left figure reaches zero as it stops.
- [ ] Record the reserve and floor this device needs, against the app's starting values.

### L. Sound (property 15) — Android

- [ ] On first switching to video, the system asks for the microphone, and the vault does not lock.
- [ ] Refused: the screen says videos record without sound and offers **Allow**. A clip has no audio track, and
      the status line marks it as without sound.
- [ ] Sound turned off with the toggle while allowed: the same.
- [ ] Granted later in Settings: the next camera opening records with sound.
- [ ] Where no shutter sound is required, starting and stopping make no sound of the app's own; where one is,
      the system's record sounds play.

### M. Shape, rotation and edge to edge (properties 16 and 17) — Android

- [ ] Photo mode: the viewfinder is 4:3; video: 16:9 (measure the preview's bounds in a dump). Point at a
      marked scene and compare its edges with the saved preview: nothing cropped.
- [ ] Turn the phone all four ways, on both lenses, in photo and video: the screen does not rotate, the icons
      do, and each capture's preview is upright in the gallery.
- [ ] Open the camera with the phone already sideways: it shows upright at once, without the vault locking.
      Leave it: the rest of the app rotates freely again.
- [ ] In split screen, or on a large screen that refuses the portrait hold, the controls stand beside the
      viewfinder and nothing overlaps.
- [ ] With gesture navigation **and** with three buttons: no control sits under the status or navigation bar;
      only the black and the viewfinder do.
- [ ] At font scale 1.5 the recording status line and the quality control still fit in portrait.

### N. Video previews (property 18) — Android

- [ ] A recorded clip and a large imported video both get an upright preview. Record how much time the preview
      adds to the large import.
- [ ] Afterwards nothing new exists in the app's private storage outside the vault's own folders, and nothing
      in its external folders.

### O. iOS — needs a device

The simulator has no camera; until a device run happens, treat these as **unverified**. Properties 11 to 18
apply to iOS too: check them as in sections I to N, with Xcode's device file browser in place of `run-as`.

- [ ] Property 1: no new item in Photos after a shot and a burst.
- [ ] Properties 2 and 3: no GPS in a stored shot, and the orientation is right at all four holds, on both lenses.
- [ ] The permission alert does not lock the vault; after a refusal the screen offers only **Open settings** —
      iOS never asks twice.
- [ ] The app-switcher snapshot covers the viewfinder.
- [ ] The camera indicator goes off on close, on leaving the app and on lock.
- [ ] A shutter sound plays where the region requires one; no copy calls the camera silent.
- [ ] Flash, focus, zoom and flip behave as in C; the preview resizes cleanly on rotation.
- [ ] Another app using the camera is reported as in use; other interruptions only as not available.
- [ ] A call or another app interrupting a recording ends it as kept or as reported failed — never a screen
      waiting forever.
- [ ] The microphone alert does not lock the vault, and the system's own record sounds play.
- [ ] The microphone indicator is lit only while a clip with sound records: never in photo mode, never with
      **Sound: off**, and off once the clip ends. Note any hitch in the preview or missing sound at a clip's
      start (the microphone joins the session then).
- [ ] The front lens offers the qualities it really records, and its clips are upright.

## Sign-off

As in [`README.md`](./README.md), plus: which orientation case the Android device landed in, the JPEG size at
the default resolution on each lens, the app's memory during a burst, each lens's qualities, the 4K bitrate and
encrypt time from J, and the reserve and floor from K. Release-blocking: A, B, E, F, I and J.
