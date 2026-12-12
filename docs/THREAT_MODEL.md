# DarkChamber — Threat Model

> What DarkChamber protects against, and what it does not. **Normative:** marketing, store listings and
> in-app copy must never promise more than this document. How the protections are built:
> [`ARCHITECTURE.md`](./ARCHITECTURE.md); the encrypted container: [`FORMAT.md`](./FORMAT.md).

## Assets we protect

- File contents (photos, videos, audio, PDFs, documents) stored in the vault
- File metadata: original filenames, MIME types, capture data, album names
- Encrypted notes
- Thumbnails and previews
- The vault catalog (what exists, how it's organized)

## In scope — threats we defend against

1. **Other apps or cloud backup services reading vault files.** Vault content lives in app-private storage and
   never enters shared MediaStore, so scanners (Google Photos backup included) never see it. It is also encrypted
   at rest. A file the user exports is the exception they choose: out-of-scope item 16.
2. **A device thief or snooping person who does not know the passphrase.** The master key is held by the platform's
   hardware-backed store, released only after a biometric check: wrapped by an Android Keystore key, or kept as an
   iOS Keychain item bound to this device and the current biometric set. Otherwise it is wrapped under the passphrase
   or the recovery key. Key material is unrecoverable without successful authentication.
   - *Planned, not built:* rate-limited unlock attempts.
3. **Casual and forensic inspection of a locked or powered-off device.** Only ciphertext exists on disk: file
   contents, filenames, metadata and thumbnails are all encrypted. A full filesystem image without the user's PIN or
   recovery key yields no plaintext from the vault. Exported files are ordinary files wherever they were saved
   (out-of-scope item 16).
   - **One exception:** a camera video interrupted by a crash or a forced stop, while being recorded or encrypted,
     leaves its plaintext scratch file in app-private storage until the app next launches (see the invariants).
   - Separately, what the app held in memory while the vault was open may have been written to the storage chip by
     the system's own memory management, which no app controls — see out-of-scope item 13.
4. **Root-level extraction of stored data.** Even with root access to the app's private directory, an attacker
   gets ciphertext plus a wrapped master key. The hardware-held copy cannot be taken off the device: Android's
   Keystore key is not exportable, and iOS's Keychain item is bound to this device and released only after a
   biometric check. The password wrap needs the passphrase brute-forced through Argon2id (memory-hard, deliberately
   slow).
5. **Cloud provider inspection (Phase 3 backup).** Providers store ciphertext with encrypted names and metadata; the
   backup design is zero-knowledge and we operate no servers.
6. **Shoulder-surfing and incidental leaks.** Screenshot blocking (`FLAG_SECURE`) on Android, app-switcher snapshot
   obscuring on both platforms. *Planned, not built:* optional tap-to-reveal for sensitive lists.
7. **The platform handing a window's text to another process.** Android builds a structure of the foreground window
   for its autofill, content-capture and assist services, which run in other processes.
   - Every window the app opens, each dialog included, excludes itself from the **autofill and content-capture**
     structures, because their text is vault content: a name search is a fragment of a file name, an album's name
     is content, and the passphrase is the way to all of it.
   - The **assist** structure is not excluded and need not be: the UI toolkit publishes no text into it, so it holds
     layout without content — a property of the toolkit, not something this app asserts.
   - Measured on a device, not assumed: out-of-scope item 9 says what was found and what it cost. Accessibility
     services are a different channel, given the screen on purpose: out-of-scope item 15.

## Out of scope — threats we do not defend against (and say so)

1. **A compromised or rooted OS with malware running at runtime.** Malware with root/system privileges can read
   process memory while the vault is unlocked and capture decrypted content then. No app on either platform can
   defend against a hostile OS; we do not claim to.
2. **Coerced unlock.** If a user is forced to authenticate, the vault opens. Duress features (decoy PIN, panic wipe)
   are planned, not built; when built they will provide partial, best-effort mitigation only, and we will describe
   them as such.
3. **Recovery of pre-import originals from flash storage.** When a user imports a file and deletes the original,
   flash wear-leveling and garbage collection may keep recoverable copies outside our control. We crypto-shred what
   we control and disclose this limit at the point of deletion (shredder design: `ARCHITECTURE.md` §10).
4. **Metadata inside an imported file.** An import encrypts the chosen bytes exactly as they are: nothing is parsed,
   rewritten or stripped on the way in. A photo's EXIF — GPS coordinates, camera serial, capture time — survives
   inside the encrypted object.
   - That is the honest trade: rewriting a file on import would silently change what the user asked us to keep, and
     break on formats we did not foresee. In the vault, that metadata is encrypted like the rest.
   - It matters when the file **leaves**: scrubbing happens on export, whose dialog lists the kinds of detail found
     before the file goes (item 16 says what is and is not removed), and later in the standalone tool
     (`ARCHITECTURE.md` §9).
   - A preview is decoded from the bytes and re-encoded as a new image, so it carries none of the original's
     metadata.
5. **Screenshot capture on iOS.** iOS does not let apps block screenshots; at most an app can detect and warn (planned,
   not built). Android
   blocking via `FLAG_SECURE` is best-effort against OS-level capture.
6. **Traffic analysis of backups (Phase 3).** Upload timing and ciphertext sizes are visible to the network and the
   storage provider. Padding/obfuscation may be considered later but is not promised.
7. **Weak user secrets.** A short passphrase protected only by Argon2id (i.e., if hardware key protections are
   somehow bypassed) is brute-forceable. Hardware gating is the practical defense today. *Planned, not built:* a
   minimum-strength nudge at vault creation and rate-limited attempts.
8. **The system clipboard, once the recovery key is copied to it.** The recovery-key screen offers Copy: copying
   twenty-six characters by hand is itself a way to lose a vault. The clipboard is a shared surface we do not
   control. What we do set, exactly:
   - **iOS** — the pasteboard write is *local only*, so Universal Clipboard does not broadcast the key over iCloud to
     every device on the same account, and carries an *expiration date* (about a minute) the system honours itself.
   - **Android** — the clip is flagged *sensitive* (API 33+), so the system shows no preview of it and keyboards that
     honour the flag keep it out of clipboard history. The flag is a hint, not a restriction: the stock keyboard
     respects it, another keyboard need not. Android offers no expiry, so the app schedules the clear itself; **if
     the process dies first, the clip stays**. The clear leaves the clipboard alone if the user has copied something
     else since.
   - **Neither platform makes the clipboard private.** Any app the user runs can read it, and before Android 13 a
     foreground app can read it silently. The user may also paste the key somewhere that syncs or is backed up.
     In-app copy says only that the key clears in about a minute and to paste it somewhere safe now — never that
     copying is secure.

9. **Autofill as a convenience, deliberately given up.** Because the app's windows are excluded from the autofill
   structures, a password manager cannot fill the passphrase field. It cannot be offered to one field alone: the
   framework marks every text field in a Compose window as fillable and fills each with its own text. A vault whose
   passphrase is the only route to its contents is the wrong place to hand that text to another process. Typing the
   passphrase remains the only path besides biometric unlock.

   What the device showed:
   - `FLAG_SECURE` **does not** cover this: with it set, focusing a text field still started an autofill session and
     sent the system's autofill service a fill request carrying one fillable field.
   - After the exclusion the session still starts — the toolkit tells the platform a field was entered, and nothing
     outside it can prevent that — but the structure carries **no fillable field at all**.
   - A dialog is its own window and needed its own exclusion; the host's was not inherited.
   - The assist structure is layout without content: the toolkit never publishes its text there.

10. **A deleted vault item, from a raw image of the storage — with the passphrase or the recovery key.** Deleting an
    item destroys its key: the catalog row holding the wrapped key is deleted, its bytes are zeroed in the database
    files as they are freed, the database's log is emptied straight after, and the encrypted file is deleted.
    Without the key the encrypted file is noise, and the app can never open the item again.
    - The app cannot control the storage chip: as with pre-import originals (item 3), flash wear-levelling may keep
      old blocks of the database, its journal or its log after the file system lets them go.
    - Someone holding **both** a raw image of the storage **and** the passphrase or recovery key could in principle
      find an old copy of a deleted item's wrapped key there, and its ciphertext, and open it. Without the passphrase
      or recovery key, the wrapped key opens nothing.
    - Delete copy therefore says the item is removed from the vault for good and DarkChamber can never open it
      again — never that it is erased, wiped, or unrecoverable by anyone. Mechanism: `ARCHITECTURE.md` §10.

11. **What a photo from the in-app camera carries, and what of it the app can clear.** A shot goes from the camera
    into memory and from memory into the vault's encryption, with no file on the way — but it is a photo like any
    other, and limits follow.
    - **Its metadata.** The app requests no location permission, so no position can be attached; it adds no metadata
      of its own beyond the orientation tag the photo needs to show upright. What the platform's camera writes —
      orientation, capture time, the device's make and model — stays in the photo, **inside the encrypted object**,
      protected like everything else in the vault. As with an imported photo (item 4), it matters when the photo
      leaves, which is where scrubbing belongs.
    - **Its bytes in memory.** The app zeroes **its own** copies of a shot — after it is saved, after a save fails,
      and when a lock abandons it. The camera framework's capture buffers, and any copy a decoder makes while
      generating the thumbnail, belong to the platform; they are freed when the platform frees them, not wiped. No
      copy may claim that a shot's memory is erased.
    - **Its sound.** On Android the app plays a shutter sound only where the platform reports the region requires
      one. iOS plays one in some regions whatever an app does; the app cannot mute it, and no copy may call the
      camera silent.

12. **What a played video or audio item, a viewed PDF or a viewed text file leaves in memory, and what streaming can
    check.** A player reads the item a byte range at a time, decrypted in memory; a PDF or a text file is read whole
    into memory. The app writes no file of any of them. Four limits follow.
    - **A played item's bytes in memory.** The app's own reader holds at most two decrypted chunks and zeroes each as
      it lets it go. Everything past that belongs to the platform: the player's read-ahead (capped at about fifteen
      seconds on Android and twelve on iOS, because all of it is plaintext), the decoders' input and frame buffers,
      and the audio and video pipelines below them.
      - They are released when the player is — on leaving the page, closing the viewer, or a lock, which does not
        wait for it — and freed when the platform frees them, **not wiped**. No copy may claim that a played item's
        memory is erased.
      - Whether AVFoundation keeps anything of a stream beyond its memory buffers has not been checked on an iPhone;
        the app hands it bytes only in memory.
    - **What is verified as it plays.** Every chunk is authenticated before any of it reaches the player: a changed,
      reordered, truncated or spliced chunk fails its tag, and playback stops there with the page saying the file
      could not be verified.
      - Streaming **cannot** check the digest of the whole plaintext, which needs every byte read first (`FORMAT.md`
        §2.3). The parts played before a damaged chunk were each authentic; a damaged chunk the player never reaches
        — past where it stopped, or skipped by a seek — goes unnoticed while playing.
      - Against anyone without the item's key the per-chunk tags already decide; the digest defends against the
        app's own chunking going wrong.
    - **A viewed PDF's bytes in memory.** A PDF is decrypted whole into one buffer the platform's renderer reads —
      on Android an anonymous memory-only file no path names, on iOS an in-memory data object — and opened only once
      the whole file, digest included, has verified.
      - While its page is shown, **all of its plaintext is in memory**, with the renderer's own parse of it and the
        pages drawn near the screen. Leaving the page, closing the viewer or a lock releases them.
      - A lock that finds a page being drawn waits for that page to finish, because a renderer cannot be
        interrupted, so the plaintext stays in memory as long as one page takes to draw.
      - The app zeroes its own transfer buffer, and on iOS the buffer it filled; Android's memory file and both
        platforms' renderers are freed when released, **not wiped**. No copy may claim that a viewed PDF's memory is
        erased.
    - **A viewed text file in memory.** A text file — plain, code, JSON, Markdown, or HTML shown as its source — is
      decrypted whole into one array of its stored size, up to 8 MiB, and decoded only once the whole file, digest
      included, has verified. The app zeroes that array as soon as it is decoded, and on every failure.
      - The decoded text cannot be zeroed: the platforms' strings are immutable. The text, any re-indented or
        formatted form of it, the widths of its characters (measured to estimate row heights), and the rows laid
        out on screen stay in memory while the page is shown, and are released — **not wiped** — when the page is
        left, the viewer closes or the vault locks.
      - While a text page is shown, **all of its text is in memory**, often more than once. No copy may claim that
        viewed text is erased from memory.

13. **Memory the system writes to storage (swap).** Phones stretch memory by compressing it and, on many, by writing
    part of it to the storage chip when memory runs short. An app cannot opt out: Android lets an app pin only a few
    dozen kilobytes. So whatever the app holds while the vault is open — decoded pictures and previews, playback
    buffers, an open PDF, a text file being read, the vault's keys themselves — may be written to the storage chip by
    the system, outside the app's control and knowledge. The app writes no plaintext file of its own beyond those the
    invariants below name; it cannot promise that nothing of an open vault ever reaches storage, and no copy may.
    What a user can do, worded at what has been checked:
    - **Restart the phone after using the vault.** A restart empties memory. On stock Android, the place on the
      storage chip the system writes memory to is encrypted with a key made at each boot and discarded at shutdown,
      so after a restart what was written there can no longer be read. Whether a manufacturer's own
      memory-extension feature writes to that same protected place has not been verified.
    - **Turn off a "RAM extension" or "memory extension" setting**, where the phone has one (the name varies by
      maker). This feature writes memory to storage on many phones; whether turning it off stops every such write
      has not been verified on every phone.
    - **Lock the vault when done with it.** A lock releases what the app held — freed, not wiped — so the less time
      the vault is open, the less of it is in memory for the system to write out.

14. **A web link opened from a file in the vault.** A Markdown file can hold links, and a reader may open one. The
    address is content of the file, and opening it hands that address to another app — the browser — which this app
    does not control. Only `http` and `https` addresses can be opened, only after a dialog the reader confirms, never
    by tapping the link alone; every other kind (`javascript:`, `intent:`, `file:`, `mailto:` and the rest) does
    nothing. What follows from the reader's Open:
    - **The address leaves the vault.** The browser receives it exactly as the file writes it, and may keep it in
      its history, suggest it later, and sync it to the reader's other devices and the browser maker's servers. The
      browser fetches the page; DarkChamber itself sends nothing — it gains no permission and no network code, and no
      part of the file but that one address is handed over.
    - **The site can learn it was opened.** A server sees the request, and an address can be built to tell who was
      sent it — a tracking link in a shared document reports when, and from what network, it was opened. The dialog
      says the site can learn this; the app cannot tell a tracking address from any other.
    - **Look-alike addresses are not detected.**
      - The dialog shows the full address as written, with the site it reaches on its own line, so a link whose
        words name one site and whose address names another is visible, as is a user part before the site
        (`https://bank.example@other.example/` reaches `other.example`).
      - Addresses holding invisible or direction-changing characters are not opened at all, nor are addresses
        holding a backslash, which browsers and iOS read differently, so the site line could not name the site
        truly.
      - Letters from other scripts that look like Latin ones (a homograph domain), and sites with similar names, are
        shown as written and not flagged: telling the real site from an imitation is left to the reader and the
        browser.
    - **The vault locks once the address is handed over** — as soon as the platform reports that an app opened it,
      because in split-screen or a floating window the browser can open beside the vault without backgrounding it.
      If no app opens it, nothing is locked and the app says the link was not opened.

15. **Accessibility services the user turned on.** A screen reader or any other accessibility service the user has
    enabled is given what the app shows, so it can read it aloud or act on it: file and album names in the gallery,
    the lines of a text page, a link's address in the confirmation, every label and message. That is the point of
    such a service, and the app supports screen readers on purpose; it cannot hand them the screen while keeping the
    vault's words from them. The service is another app with the user's permission, outside this app's control: what
    it does with what it is given — keep it, send it anywhere — is up to that app. This is separate from the
    autofill and content-capture structures (in-scope item 7), which the app does keep vault text out of. Turn on
    only accessibility services you trust: while one is on, it sees what you see in the vault.

16. **A file exported from the vault.** Export is the one way a file's contents leave the vault for shared storage,
    and only on the user's word: from the viewer or a selection, through a dialog that names what leaves, to a place
    the user picks in the platform's own picker — a folder, or for one file on Android a save location. What follows
    from Save to…:
    - **It is an ordinary file from then on.** It is not encrypted there.
      - Any app that can read that place can read it; the phone's media index can list it, a gallery app can show
        it, and a service that syncs or backs up that folder can upload it.
      - A place the picker offers may belong to a cloud provider (a Drive or iCloud folder), which uploads what is
        written there; DarkChamber sends nothing itself.
      - The dialog says the file leaves the vault, is not encrypted there, and that anything that can open that
        folder can open it.
      - Deleting it later is the platform's delete, with the flash-storage limits of item 3.
    - **Its name goes with it, unchanged.** A camera file's name carries the date and time it was taken; the dialog
      says names are not changed. The platform's picker may remember the folder or the file among its recent places.
    - **What cleaning removes.** "Remove location and camera details" is on by default, for that export only. It
      cleans JPEG, PNG, HEIC/HEIF and MP4/MOV/M4A files, recognised from their bytes rather than their name or type.
      It removes:
      - a photo's Exif, XMP and IPTC blocks and its comments — location, camera make, model and serial number, owner,
        dates, software, maker notes, the small preview inside the Exif block;
      - anything after a JPEG's main image (a secondary image such as an HDR gain map, a motion photo's video, a
        maker's trailer);
      - a PNG's text, time and unknown chunks;
      - in a movie, the user-data, metadata and XMP boxes and the creation and modification times.

      What the picture needs to show as it did is kept: its orientation (rewritten on its own, or the rotation HEIC
      and video keep elsewhere), colour profiles, and a PNG's colour and HDR signalling. A JPEG's HDR gain map is one
      of those secondary images, so such a photo leaves in standard range. The dialog lists the kinds of detail it
      found before Save to….
    - **What cleaning does not remove.**
      - The picture and the sound — faces, places, reflections, writing in the scene, voices; the camera sensor's own
        noise pattern, which can tie photos to one camera; the file's name and size.
      - Everything in a format it does not clean: PDF, WebP, AVIF, Office documents and every other kind leave
        exactly as stored, and the dialog says so first.
      - What the scrubber does not read, in a cleaned file: in a movie, a subtitle or text track (some drones write
        their position there, and it is not detected), the encoder's or camera's name in a track's description, and
        in a recording made in fragments, the wall-clock time stamped on it; in a HEIC, its thumbnail and any other
        image items (depth, HDR gain maps) as they are.
      - These count as "couldn't be cleaned": a movie carrying a timed metadata track (location or sensor readings
        recorded over time — some phones' cameras write one into every video, Pixel phones among them, so those
        videos can't be cleaned yet); a photo or movie holding a block the scrubber does not know (the video inside a
        Samsung motion photo saved as HEIC, a vendor's block, a content-credentials block); and a file whose
        structure is damaged or passes the limits set on untrusted input. Such a file is skipped unless the user
        chooses, as a separate choice, to export such files as stored. A supported file never leaves uncleaned
        without that choice.
      - With the switch off, every file leaves as stored, and the dialog says the details go with it.
      - Cleaning is not anonymising: no copy may call an exported file anonymous, untraceable, safe or free of all
        metadata.
    - **A file the vault cannot verify does not stay.** The write reads each item through the vault's whole-file
      read, which checks every chunk and then the whole file's digest; a file that fails either is deleted from the
      destination and counted as couldn't be verified. A failed digest is known only after the last byte, so the
      file was briefly complete there before its delete.
    - **A stopped, locked or failed file is deleted — deleted, not wiped.** A lock, a stop or a failure while a file
      is being written deletes that file (best effort: a destination that refuses the delete leaves it), and starts
      no other; files already finished stay, complete. The deleted blocks are the storage's, as in item 3.
      - Leaving the app locks the vault and so stops the export; the screen is kept on while it writes so that a
        screen timeout does not.
      - A lock is reported on the next unlock as files not finished — a count, never a name.

17. **A file shared from the vault, or opened in another app.** Share and Open in… go through the export dialog and
    the same write as Save to… — the same cleaning and choices, item 16 — but each file becomes a **copy kept inside
    the app's own storage**, handed to the app the user picks from the platform's sheet (Android's app chooser,
    read-only for that app alone; iOS's share sheet). What follows:
    - **The copy is plaintext on the phone for a while.** It sits in a folder of the app's own, beside the vault and
      outside it. It is not encrypted, and not wiped by a lock (the pick itself locks the vault, and the app picked
      may still be reading). Other apps cannot reach it except through the grant for that hand-off: to the app
      picked, and on Android to the system's chooser, which reads it to show a preview.
      - On Android it is kept for the time the user chose in the dialog (2, 5, 15 or 30 minutes after the pick); a
        share made while earlier copies are still kept moves every copy's deadline to the later of the two. On iOS
        it is kept until the share sheet closes.
      - It is **deleted, not wiped**: the deleted blocks are the storage's, as in item 3.
    - **Deletion can come late on Android, never later than the next start.** While the app runs, the copies are
      deleted at the deadline. When it does not, Android wakes the app with an alarm set early enough that even its
      latest firing comes by the deadline — but Android may hold an app back longer (battery saving, app standby, a
      maker's battery manager: half an hour, and once days, were measured).
      - The next time the app starts after the deadline, every copy past it is deleted, and any copy whose deadline
        is missing or unreadable. A force-stop or a reboot drops the alarm; the next start then deletes them.
      - The dialog and the notification say "about" and "later if Android holds DarkChamber back" — never "exactly".
    - **The app picked keeps what it received.** Receivers copy the file when the user acts in them (measured:
      Gmail, Drive, WhatsApp, Telegram and document viewers all copied within seconds of the user's own tap) and may
      store, upload or sync it; deleting the copies here does not remove it there. The dialog says so, and that
      changes made in an app opened with Open in… do not come back to the vault.
    - **That something was shared can be seen.** While copies are kept, a band at the top of every screen — the lock
      screen included — and, on Android, a notification shown on the lock screen (from Android 13 only with the
      user's permission; before 13 without asking) say that shared copies exist and when they are deleted, with
      Delete now.
      - They name no file, type or count; anyone holding the phone can still learn that something was shared
        recently.
      - Deleting needs no key, so Delete now works while the vault is locked.
    - **A copy can be served after the vault is locked.** A receiver reading the copy may start the app's process to
      serve it, and the vault's lock does not stop that until the deadline; this is the point of keeping the copy.
      A share whose writing was interrupted, for which no app was picked, or which the vault locked before a pick,
      keeps nothing: its copies are deleted at once, and a pick that arrives after a lock hands nothing over.
    - **The only work the app does in the background** is this deletion: on Android the alarm may start the app's
      process to delete copies past their deadline and set the next alarm. Nothing else runs while the app is not in
      front.

## Security invariants (enforced in code review)

- Plaintext exists only in memory, in app-private `tmp/`, or — for a share — in the app-private shared copies'
  folder for the time the user chose (out-of-scope item 17); never in shared storage — **except a file the user
  explicitly exports, to the folder they pick, after the export dialog** (out-of-scope item 16). This governs what
  the app writes; memory the system itself writes to storage is out-of-scope item 13.
- Any plaintext temp file is deleted immediately after use and on vault lock.
- **A camera photo never touches a file.** It is captured into memory and handed straight to the encrypting import;
  neither platform's save-to-file capture is used, and the import does not stage it in `tmp/`. Nothing about a shot
  reaches shared storage or the system photo library.
- **A camera video passes through one plaintext file in app-private `tmp/`** while it is recorded and encrypted —
  the one place this app's own capture writes plaintext to disk.
  - The file has a random name, there is never more than one, and it is deleted after the encrypt, on every
    failure, on lock, and on the next launch after a crash.
  - As for the shredder, deleted flash blocks may outlive the delete (wear-levelling): the contents can survive on
    the storage chip after the file is gone, out of reach of any app but not of forensic recovery from the chip.
  - Nothing about a clip reaches shared storage or the system photo library.
- **A video or audio item plays from memory only.** The player reads it through the vault's range reader; there is
  no player cache, no file and no `tmp/` stage. Nothing about it reaches a media session, a notification, the lock
  screen or an external playback route, and the player asks for no permission the app did not already hold.
- **A PDF is shown from memory only.** It is decrypted into a buffer no path names — an anonymous memory file on
  Android, in-memory data on iOS — and handed to the platform's renderer only after the whole file has verified;
  there is no file, no `tmp/` stage and no cache of the document or its drawn pages. Where the platform can render
  only from a file (Android before 11), PDFs are not shown at all.
- **A text file is shown from memory only, and never through a web engine.** It is decrypted into an array, decoded
  only after the whole file has verified, and drawn by the app's own code; no web view and no platform HTML parser
  ever receives vault content, and nothing on a text page can be selected or copied. A link in it opens only after
  the reader confirms a dialog showing the full address, only for `http`/`https`, only through the one link-opening
  seam, and the vault locks once the address has been handed over (out-of-scope item 14).
- **An export writes plaintext only where the user picked, and only through the export.**
  - The dialog comes first; the platform's picker returns the place; a destination creates each file there and the
    item streams into it straight from the vault's verified whole-file read — no `tmp/` stage, no cache, no copy
    inside the app.
  - Cleaning is on by default; a supported file that could not be cleaned leaves only by the user's explicit choice;
    a file that fails verification is deleted from the destination; the file being written when a lock, stop or
    failure comes is deleted.
  - Architecture rules confine the save and folder pickers, the destination types and the platform calls that write
    into a picked place to the export's own files (out-of-scope item 16).
- **A share writes plaintext only into the shared copies' folder, and keeps it only to its deadline.**
  - It goes through the export's dialog and write — cleaning and verification included — into one copy per file,
    all or nothing: a lock, stop or failure while writing, no app picked, or a lock before the pick deletes every
    copy of that share.
  - Android's file provider serves that folder alone, read-only, to the app picked; nothing else of the vault is
    reachable through it.
  - The copies are deleted at their deadline (or as iOS's share sheet closes), by Delete now, and at the next start
    past the deadline or without a readable one.
  - Architecture rules confine handing a file to another app to the two share sheets, creating a copy to the share's
    destination, background work to the deletion's alarm, and notifications to the copies' notice, which names
    nothing (out-of-scope item 17).
- No plaintext thumbnails outside the encrypted thumbnail store. A preview is generated in memory, sealed under its
  own key and written only there; no image cache on disk, at any layer, ever holds what it decrypted.
- **Decrypted previews do not survive a lock.** The gallery's in-memory cache of decrypted images (so scrolling does
  not decrypt a tile repeatedly) is vault content like any other: it is emptied in the same teardown that zeroizes
  the MasterKey and purges the scratch directory. A locked app still holding pictures of the user's files looks
  exactly like a locked app, so nothing but this invariant would catch it.
- Raw MK/DEKs are zeroized best-effort after use (GC-copy limits acknowledged).
- The vault locks when the app goes to the background. **One exemption:** a file picker or a share's chooser the app
  launched itself (with the notification permission prompt asked just before it) is a separate activity on Android,
  so reaching it can background us — locking there would destroy the screen the result returns to, making import,
  export and share impossible.
  - While such a handoff is outstanding the lock is *deferred*, never skipped: the MasterKey stays in memory for the
    length of the pick, a watchdog locks the vault if the picker is abandoned (2 minutes of the phone awake), the
    screen turning off ends the exemption at once, and the app-switcher card stays blank throughout.
  - A share's pick then locks the vault itself, as soon as the platform reports it.
  - Nothing else — the home button, another app, the screen locking — is exempt.
- **A lock always wins over work in flight.** An import runs for as long as its files take and belongs to the
  unlocked session, not a screen, so leaving the gallery does not abandon it. Locking still ends it: the session's
  work is cancelled *before* the MasterKey is zeroized, the encrypt notices within a buffered read, and the
  interrupted file leaves no object, no catalog row and no scratch. Nothing about a running import is persisted
  across a lock, which is why the app warns before an import rather than explaining afterwards.
- **Every window that shows vault content is excluded from the platform's autofill and content-capture
  structures.** A dialog is its own window and does not inherit the host's exclusion, so each asks for it itself; an
  architecture rule fails the build when a dialog is opened without it, because the next dialog to hold a text field
  is the one that would forget.
- A violation of any invariant is a P0 security bug, regardless of user impact observed.

## Reporting

Vulnerabilities: see [`SECURITY.md`](../SECURITY.md) at the repository root for the disclosure process and timelines.
