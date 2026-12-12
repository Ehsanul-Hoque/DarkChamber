# DarkChamber — Architecture

> How DarkChamber is built and why it is shaped that way. Companions:
> [`THREAT_MODEL.md`](./THREAT_MODEL.md) (what we defend against — normative for every claim),
> [`FORMAT.md`](./FORMAT.md) (the `.dchm` container — normative for every implementation),
> [`DESIGN.md`](./DESIGN.md) (the visual language), [`engineering/`](./engineering/) (modules, patterns, testing).
> Roadmap: [`../ROADMAP.md`](../ROADMAP.md). Decisions: [`ADR/`](./ADR/).

Kotlin Multiplatform with Compose Multiplatform UI, for Android and iOS.

**Status.** Phase 0 (the encrypted-vault core) is complete. Phase 1 is in progress: the gallery, import, albums,
the private camera (photo and video), the viewer (image, video, audio, PDF, text, Markdown), delete, export to a
folder with metadata cleaning, and share / "open in…" through short-lived cleaned copies are built. Next: session
polish and settings (recovery-key entry, a settings screen, the light theme).

---

## 1. Overview

```
┌────────────────────────────────────────────────────────────┐
│                  Compose Multiplatform UI                  │
│        (screens, navigation, viewers, camera UI)           │
├────────────────────────────────────────────────────────────┤
│                     feature modules                        │
│                  vault · camera (built)                    │
├────────────────────────────────────────────────────────────┤
│                     shared core (KMP)                      │
│  crypto · storage · db · vault · scrub · model · logging   │
│  designsystem                                              │
├────────────────────────────────────────────────────────────┤
│              platform seams (bound in :app)                │
│  Keystore/StrongBox ↔ Keychain                             │
│  CameraX ↔ AVFoundation      Media3 ↔ AVPlayer             │
│  BiometricPrompt ↔ LocalAuthentication                     │
│  FLAG_SECURE ↔ snapshot blur                               │
└────────────────────────────────────────────────────────────┘
```

### Module layout

Each module in full, with its dependency rules: [`engineering/MODULES.md`](./engineering/MODULES.md) §1.

| Module                  | Contents                                                                                                                                                 |
|-------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------|
| `:core:model`           | `VaultError`, `Outcome`, shared domain types                                                                                                             |
| `:core:crypto`          | the `.dchm` codec, key hierarchy, `VaultSession`, the `SecureKeyStore` / `BiometricAuthenticator` seams — the only module that touches cipher primitives |
| `:core:storage`         | the app-private file layout (§4); no `core:crypto` dependency                                                                                            |
| `:core:db`              | the SQLDelight catalog (§5); no `core:crypto` dependency                                                                                                 |
| `:core:vault`           | `VaultObjects` — the one place crypto, storage and db compose (§3.3)                                                                                     |
| `:core:scrub`           | the metadata scrubber (§9)                                                                                                                               |
| `:core:designsystem`    | theme and tokens per [`DESIGN.md`](./DESIGN.md), icons, `ExcludeFromPlatformStructures` (§7)                                                             |
| `:core:logging`         | Kermit plus the redaction boundary                                                                                                                       |
| `:core:testing`         | Compose UI-test and copy-test support                                                                                                                    |
| `:feature:vault`        | gallery, import, albums, viewer, delete, export, share                                                                                                   |
| `:feature:camera`       | the private camera (§6)                                                                                                                                  |
| `:app`                  | composition root (Koin), every platform seam, the session gate (§8), the shared-copies keeper (§9)                                                       |
| `:androidApp`, `iosApp` | thin platform hosts                                                                                                                                      |
| `:konsist`              | architecture and security-invariant rules                                                                                                                |

Notes, the standalone scrubber, the external-file shredder and backup have no module yet (§9–§12).

### Key dependencies

Pinned in `gradle/libs.versions.toml`.

| Concern           | Library                                                                 | Notes                                                     |
|-------------------|-------------------------------------------------------------------------|-----------------------------------------------------------|
| Crypto primitives | `dev.whyoleg.cryptography-kotlin`                                       | Pre-1.0: pinned exactly, behind our own `CryptoEngine`    |
| Argon2id          | BouncyCastle (Android), vendored `phc-winner-argon2` via cinterop (iOS) | Behind `core:crypto`                                      |
| DB                | SQLDelight                                                              | Sensitive columns encrypted at the application layer (§5) |
| Serialization     | kotlinx.serialization (CBOR)                                            | Headers and metadata blobs                                |
| DI · navigation   | Koin · Decompose                                                        | Session gate in the component tree (§8)                   |
| Camera            | CameraX · AVFoundation, directly                                        | Behind the `CameraController` seam (§6)                   |
| Playback          | Media3 ExoPlayer · AVPlayer                                             | Decrypting data sources (§7)                              |
| Images            | Coil 3                                                                  | Gallery thumbnails; memory cache only (§7)                |
| Markdown          | `org.jetbrains:markdown` (parser only)                                  | Our own Compose code draws the tree (§7)                  |

**Rule:** young or single-maintainer libraries sit behind interfaces we own, so a dead upstream is replaced without
touching feature code.

## 2. Threat model

See [`THREAT_MODEL.md`](./THREAT_MODEL.md). Its security invariants are enforced in review; a violation is a P0 bug.

## 3. Cryptography integration

The key hierarchy, container, KDF parameters and cipher registry are specified in [`FORMAT.md`](./FORMAT.md) §2–§5.
In short: a random 256-bit MasterKey (MK) is wrapped three ways — by a hardware-keystore key, by an Argon2id key from
the passphrase, and by the recovery key. MK wraps a per-object DEK; each object is chunked AES-256-GCM. A password
change re-wraps MK only; destroying a DEK crypto-shreds one item; destroying the MK wraps crypto-shreds the vault.

This section covers only the platform integration.

### 3.1 Platform key storage (`expect/actual SecureKeyStore`)

|                         | Android                                                                                          | iOS                                                                              |
|-------------------------|--------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------|
| HW wrap key             | Keystore AES-GCM key: auth-required per use, `setUnlockedDeviceRequired`, StrongBox when present | Keychain secret, this-device-only, `.biometryCurrentSet` access control          |
| Biometric gate          | `BiometricPrompt` (`BIOMETRIC_STRONG`) with a `CryptoObject`                                     | `LocalAuthentication`; the evaluated `LAContext` is passed to the Keychain query |
| Biometric re-enrollment | Invalidates the key                                                                              | Invalidates the item                                                             |

Unlock is cryptographic, not a UI check: the hardware wrap opens only after a fresh biometric auth. A key that
re-enrollment invalidated reads as `IntegrityFailure`, which sends the user to the passphrase.

**Planned, not built:** a failed-attempt policy (backoff after 5 failures; after a user-set count, optionally an
intruder capture or a panic wipe, §10).

### 3.2 Key material hygiene

Raw MK and DEKs live only in memory, in one `VaultSession`, zeroed best-effort on lock (`ByteArray.fill(0)`; the
limits of GC copies are in the threat model). The app never writes them anywhere. The system may still write the
memory holding them to storage under memory pressure, which no app can prevent (`THREAT_MODEL.md` out-of-scope
item 13).

### 3.3 Vault object pipeline (`core:vault`)

`core:crypto`, `core:storage` and `core:db` do not depend on each other; `VaultObjects` in `core:vault` composes
them. Every call returns `Outcome`, and `core:vault` imports no cipher primitive. API detail:
[`engineering/MODULES.md`](./engineering/MODULES.md) §1.

- **`importObject`** — mint a DEK (wrapped under MK), stream-encrypt the source into a `.dchm` object with an atomic
  write, seal `enc_meta` under MK, then insert the `items` row with the wrapped DEK and the plaintext size.
    - Bounded RAM. The codec reads its source twice, so it needs a re-openable source.
    - Fail-closed: a failed row insert deletes the new object; a codec error aborts the write.
- **`openObject`** — unwrap the DEK, stream-decrypt to a sink in bounded RAM, checking every chunk's tag and then
  the whole-object digest (`FORMAT.md` §2.3).
- **`openRange`** — a `RangeReader` with the plaintext `length` known at open; each read decrypts only the 1 MiB
  chunks it touches. This is what seeking, frame grabbing and export planning use.
    - The open checks the container's exact length and authenticates the last chunk, so a damaged or truncated
      object fails at once.
    - The reader never holds the key: each chunk unwraps the DEK through `VaultSession.useDek` for that chunk.
    - It keeps at most two decrypted chunks, zeroed when dropped, on close and on a refused read.
    - Every read checks the session is open and the caller still wants it, so a lock stops even a read from a
      cached chunk.
    - A tag failure is `IntegrityFailure`, never a short read. A range read cannot check the whole-object digest.
- **`openMeta`** — decode `enc_meta` without touching the object store (cheap for a listing).
- **`shredObject`** — delete the row (destroying the wrapped DEK) **first**, then best-effort delete the bytes. A
  failed byte delete does not un-shred.

Bounded RAM is proven by a streaming test at a configurable size (2 GiB opt-in) and an on-device checklist.

## 4. Storage layout (app-private only)

```
<root>/        Android: filesDir/vault · iOS: Documents/vault, excluded from backup
 ├─ objects/ab/cd/<id>.dchm     encrypted objects (sharded)
 ├─ thumbs/<id>.tdchm           encrypted thumbnails
 ├─ keys/mk.wrapped             MK wraps (hardware / passphrase / recovery)
 ├─ db/catalog.db               SQLDelight catalog (fields encrypted, §5)
 ├─ tmp/                        scratch, purged on lock and on launch
 └─ shared/<share>/<copy>/<name>, shared/deadline
                                a share's cleaned plaintext copies, kept to their deadline (§9)
```

Rules:

- **Nothing is written to shared storage** except a file the user explicitly exports (§9).
- Plaintext may exist only in memory, in `tmp/`, or for a share in `shared/` for the time the user chose.
- Writes are atomic (temp sibling + rename). fsync before the move is a known v1 gap.
- `tmp/` is purged on lock and at app start; each user deletes its own file on every way out.
- `shared/` is **not** purged by a lock, because a share's pick locks the vault while the picked app may still read.
  Its copies are deleted at their deadline, by Delete now, and at any start of the vault past the deadline or with no
  readable one.
- Backup: Android `allowBackup="false"` plus deny-all backup and data-extraction rules, so device backups cannot carry
  wrapped keys with ciphertext; iOS sets `isExcludedFromBackup` on the root. Phase 3 backup replaces OS backup.

`VaultStorage` (`core:storage`) owns this layout under an injected root; the app module resolves the root and sets
the backup exclusion. It depends on `core:model` and kotlinx-io only — `.dchm` bytes pass through as opaque streams.
Its surface (object store, positioned reads, thumbnails, key blobs, scratch, the shared-copies area):
[`engineering/MODULES.md`](./engineering/MODULES.md) §1. Points of design:

- **Positioned reads** use the platform's own (`FileChannel` on Android, `pread` on iOS), because kotlinx-io only reads
  forwards and a chunk deep in a large video should cost only that chunk.
- **`useSpilledCopy`** copies a one-shot source (a provider stream that opens once) into `tmp/` for the codec's
  second pass. It is a fallback, never the default.
- **`newScratchFile`** gives a camera recording a random name in `tmp/`; the name says nothing about the clip.
- **The shared-copies area** gives each copy its own random folder, so two items of one name both keep it; a name that
  could leave its folder is refused. The deadline is written atomically; an unreadable one reads as none. A deadline
  further ahead than any share keeps (the clock set back) counts as past. `hasRoomFor` needs the planned total plus
  64 MiB free, and refuses when free space is unknown. The area is not encrypted, by design: it holds what the user is
  handing out.

### Import progress and stopping

- **Progress is a phase plus bytes read in it, never a percentage.** The caller owns the denominator, since only it
  knows if the platform gave a size; a file with no size gets an indeterminate indicator.

  | phase      | covers                                 | divisor          |
  |------------|----------------------------------------|------------------|
  | copying    | draining a one-shot source into `tmp/` | the payload size |
  | encrypting | the container's two passes             | twice that       |
  | previewing | the preview encoder's reads            | none             |

  Bytes add up within a phase and restart at each boundary.
- **The stop predicate is the same check a lock uses**, polled on every read of the payload. Cancelling the coroutine
  would only act at the end of the file. One predicate means a user stop gets the lock's fail-closed teardown: no
  object, no row, no scratch.
- **The first open of a provider's file happens outside `core:vault`.** A provider may block in its open for minutes
  (Google Drive downloads the whole file there). The import takes an already-open source, and the coroutine-aware
  caller does the open where it can stop waiting. That open runs detached from the session — the one thing that
  outlives a lock — and holds only a file descriptor, which an abandoned open closes unread.
- **Stopping does not stop the provider's transfer.** No API can. The download finishes and is discarded. The import
  screen says so, since on a metered connection that costs the user data.
- Residual: a cache evicted mid-import puts a later open back into a download that only the per-read check can reach.

## 5. Catalog database

The DDL lives in the `.sq` files in `core:db`; this section is the design.

| Table       | Purpose                                                             | Encrypted columns         | Plaintext columns (why)                                                                |
|-------------|---------------------------------------------------------------------|---------------------------|----------------------------------------------------------------------------------------|
| `items`     | One row per vault object (files and notes; `kind` tells them apart) | `enc_meta`, `dek_wrapped` | `id`, `album_id`, `kind`, `size`, `created_at` — sorting and paging without decryption |
| `albums`    | Albums (§5.1)                                                       | `enc_name`                | `id`, `kek_variant` (reserved for a per-album key), `created_at`                       |
| `audit_log` | Break-in events (Phase 2)                                           | event payload             | `id`, `timestamp`                                                                      |

- **`kind` values** (`VaultItemKind` in `core:model`): `UNKNOWN = 0`, `FILE = 1`, `NOTE = 2`. They are persisted, so
  after v1.0 the mapping may only grow, never be renumbered. Zero is not a real kind, so a defaulted or corrupt row
  decodes as `UNKNOWN`; an unknown code never throws, so an older build survives a newer build's rows.
- **Field encryption** is AES-GCM under MK. The database file itself is not encrypted in v1; SQLCipher is a possible
  later defence in depth.
- **`enc_meta`** holds the name, the MIME type and the item's **wrapped** thumbnail key.
    - A thumbnail is its own `.dchm` object with its own DEK (`FORMAT.md` §2), so the row must say how to open it.
    - It is stored wrapped because a listing decodes `enc_meta` for every row; raw keys would put one DEK per item in
      gallery state that can outlive a lock.
    - The blob is versionless CBOR: unknown keys are ignored and missing keys take defaults, so fields (dimensions,
      duration, capture date) can be added later without breaking older builds. `.dchm` headers stay strict.
- **No search index.** Vault scale is thousands of items; a search is a case-folded substring scan over the names the
  listing already decrypted. An index would be a second copy of every name to keep current. Case folding is not locale
  collation.
- **Newest first**, ties broken by id, so the order is total and stable (a batch import writes many rows in one
  millisecond). The user's chosen order is applied above the catalog (§5.1).
- **Fail closed.** Errors map to `VaultError.Db`; `CatalogStore.create` refuses a half-open catalog.
- **Migrations** are committed with each schema change; `verifyMigrations` guards the schema dump. A failed migration
  refuses to run rather than risk the catalog. The upgrade gate from every released version is §14.
- The platform driver (`AndroidSqliteDriver` / `NativeSqliteDriver`) and the `<root>/db/catalog.db` path are bound in
  the app module; tests inject in-memory drivers.

### 5.1 Albums

An album is a **label on an item, not a container**: `items.album_id` is nullable, so an item is in one album or
none.

- **Three listings: all, one album, unfiled.** Unfiled cannot be an id (`album_id = ?` never matches `NULL`), so the
  filter is a three-case type. When assigning, `null` does mean "unfile".
- **Deleting an album keeps its items** — they become unfiled. Deleting a row *is* the crypto-shred and there is no
  trash, so folder semantics would destroy files on a gesture aimed at a label. The confirmation says where the items
  go.
- **The two writes are ordered.** Clear `album_id` on the items first, then delete the album row. Interrupted, this
  leaves an empty album; the other order would strand items under an album that no longer exists.
- **Assignment is one write for a set**, so listings re-emit once, not per item. It reports how many rows changed: an
  item shredded meanwhile is skipped.
- **Counts and covers come from one listing query**, not stored counters. Album names are decrypted per emission — one
  small ciphertext per album, none per item.
- **A filed item's album name is mapped in memory by id** from that album listing, never read from the item's row.
  Keep it so: a second decrypt per tile makes a fixed cost grow with the vault. Only the all-items listing subscribes
  to album names.
- **An album is not a security boundary.** Names are sealed under MK like item metadata; `kek_variant` reserves room
  for a per-album key that does not exist (§10). No copy may imply filing adds protection.
- **A name that will not open is shown as unverifiable, never hidden** — hiding it would conceal tampering and strand
  its items. It can be deleted but not renamed.
- **Order and name search cannot be SQL** — the name is inside `enc_meta`. They are applied above the catalog to rows
  already decrypted; the subscription is keyed by the filter alone, so typing does not re-decrypt every row.

## 6. Private camera

Sensor → JPEG, or a clip (MP4 on Android, QuickTime on iOS) → the vault's encrypting import → `objects/`. **A photo
never touches a file; a video passes through one plaintext file in `tmp/` while it is recorded and encrypted**, then
is deleted (`THREAT_MODEL.md`). `:feature:camera` owns the screen and save path; the platform camera is the
`CameraController` seam, implemented in `:app` with CameraX and AVFoundation directly.

**Photos.**

- **Memory only.** Bytes come from `ImageCapture`'s in-memory callback (Android) or the `AVCapturePhoto`'s data (iOS).
  No save-to-file API is used: CameraX's saver stages through a file. The import reads the array in place, with no
  spill.
- **Orientation is written in memory** into the JPEG's EXIF tag on Android; iOS sets it at capture. Pixels are never
  re-encoded.
- **No location.** The app holds no location permission. What the platform writes (orientation, time, make and model)
  stays inside the encrypted object. A "keep capture metadata" setting is planned with the settings screen.
- **Shutter sound only where the region requires one** (Android plays the system click there; iOS decides for itself).
- **The app's own arrays are zeroed** after a save, a failure, or a lock. Platform and decoder buffers are out of reach.
- **A bounded queue in the session.** At most three photos are held at once; the shutter disables at the bound.
  Closing the camera lets queued saves finish; a lock abandons them.

**Video.**

- **One scratch file per clip, one at a time.** A random name in `tmp/` (§4), never `MediaStore`, Photos or a
  platform-chosen path. A video lane in the session encrypts it through the ordinary import, then deletes it. A
  second recording waits until the first is saved.
- **The file is deleted on every way out** — saved, failed, too short, or abandoned by a lock. A crash leaves it to the
  next launch's purge, with no partial object or row.
- **A size limit set before recording**: half the free space after a reserve, since clip and ciphertext coexist until
  the encrypt ends. The recorder stops itself there and the clip is kept. Below a floor, or with free space unknown,
  recording does not start. No duration cap.
- **Endings are typed, never exceptions**: finished, stopped for space, too short, failed, abandoned. The platform's
  error text is never carried, since it can name the file.
- **Closing finishes the recording first** (up to about three seconds); a finish that never comes counts as abandoned.
- **A lock always wins.** It abandons a recording and stops an encrypt within a read. What was lost goes to a not-saved
  record in the session gate, shown after unlock as counts by reason. A clip whose album was deleted meanwhile is saved
  unfiled.
- **Sound is optional.** The microphone is asked for once, when switching to video; refused, clips have no audio track
  and the screen says so.
- **Previews** are one frame about a second in, taken from **the encrypted object just written** through `openRange`
  (§3.3) — nothing is written for them. If that read-back fails authentication, the object is deleted and the import
  fails. A preview failure otherwise never fails an import.
- **CameraX logs errors only**, because at debug level its recorder logs the output path.
- **iOS video is not yet verified on a device** (the simulator has no camera).

**The screen.**

- The camera is open only while its screen is started, so the platform indicator never outlasts the viewfinder.
- The preview is in the app's own window, so the whole-app window protection (§7) covers it.
- It opens on the listing it came from and files new items there.
- The last-shot tile is the gallery's `VaultThumbnail`, passed in as a slot, so it uses the session's one image loader.

**Planned, not built:** video with no plaintext file at all — encrypting the recorder's output as it is written. It
needs a byte-level recorder output on both platforms; until then the scratch file is the disclosed cost.

## 7. Viewers (per-type presenters over one blob store)

| Type                 | Android                                                                                                                                | iOS                                                                        |
|----------------------|----------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------|
| Image                | Decrypt whole into memory → `BitmapFactory`, subsampled, EXIF orientation applied                                                      | Decrypt whole into memory → ImageIO at the target size (orientation, HEIC) |
| Video / audio        | Media3 custom `DataSource` mapping byte ranges to chunks                                                                               | `AVAssetResourceLoaderDelegate` serving decrypted ranges to `AVPlayer`     |
| PDF                  | Decrypt whole into an anonymous memory file (`memfd`, Android 11+) → `PdfRenderer`; not shown before 11                                | Decrypt whole into `NSMutableData` → CoreGraphics; zeroed on close         |
| Text, Markdown, HTML | Shared code: decrypt whole into an array of the stored size, decode after verify; Markdown drawn by our own code; HTML shown as source | Same                                                                       |
| Other                | "Open in…" through the export dialog (§9)                                                                                              | Same, through the share sheet                                              |

The rules all viewers share:

- **Decode only after the whole read verifies.** Chunks verify one by one and the digest comes last, so a buffer read
  early may hold a tampered file. Any failure drops it and shows "could not be verified"; nothing is drawn.
- **Buffers are sized from the plaintext `size` column and zeroed on every path.** Platform decoder buffers are not
  claimed. Size limits cost no decrypt: images over 64 MiB, PDFs over 128 MiB, text over 8 MiB or 2 Mi lines are
  refused.
- **A lock or a swipe stops a decrypt within a chunk.** The buffer refuses writes once its coroutine is cancelled.
- **Nothing is written.** No disk cache, no player cache, no `tmp/` file. Decoded pictures, players, PDF pages and text
  are held apart from screen state (a Konsist rule) for the page shown and its neighbours, and dropped on a lock.
- **The viewer swipes through the listing it came from** — the grid's filter, order and search, handed over in memory.
  Its navigation config holds only the filter and the start id.

**Images.** Decoded by a platform seam, not the gallery's loader (Skia on iOS reads no HEIC), subsampled to about
twice the screen's long edge.

**Video and audio.**

- A page hands its `openRange` reader to the platform player through the `VaultPlayer` seam. Read-ahead is capped
  (about 10–15 s on Android, 12 s on iOS), since everything buffered is plaintext.
- **Nothing outside the app learns what plays**: no media session, notification, lock-screen card, remote commands,
  AirPlay or casting. Media3's logging is off, and the `WAKE_LOCK` and `ACCESS_NETWORK_STATE` permissions it brings
  are removed.
- One player, for the page shown; leaving pauses, remembers the position in memory, and releases it.
- **Failures are told by where they came from**, never from error text: a chunk that fails verification stops playback
  there with a warning; a newer format gets the update page; a decoder refusal says the device cannot play it, which is
  not damage.
- **Screen state is put back** when the page changes, the viewer closes or the vault locks: brightness (window on
  Android, whole phone on iOS, restored exactly), a held orientation, and keep-awake. Keep-awake matters because a
  sleeping screen backgrounds the app, which locks the vault; one holder per screen is shared with export (§9).
- **A lock does not wait for a player.** It silences it, then releases it off the main thread; later reads fail.

**PDF.**

- The platform buffer is filled by the decrypt; the renderer opens it only after the digest verifies, so a document is
  never parsed from a tampered file. On Android the memory file's pages are freed by the kernel, not wiped.
- On Android before 11, PDFs are not shown, rather than written to `tmp/`.
- Every renderer call runs on one single-call dispatcher per viewer. A lock queues the close behind a page being drawn;
  nothing is decrypted after it.
- Pages are pictures only (no links, no text layer), capped at 16 Mi pixels each.

**Text and Markdown.**

- Which items are text is decided from the stored type or extension before any read; the bytes must then be strict
  UTF-8 or UTF-16 with a byte-order mark, with no NUL.
- One text file is read at a time. Strings cannot be zeroed, so decoded text is released, not wiped.
- **Formatted is a view, never a rewrite.** JSON is re-indented by whitespace only. Markdown up to 1 MiB is parsed by
  `org.jetbrains:markdown` and drawn by our own code; images are shown as their description and never fetched.
  Too-deep nesting, a time limit, or invalid JSON falls back to the file as written.
- **No web view and no platform HTML engine** (`Html.fromHtml`, iOS HTML import) anywhere: they cache, fetch and run
  scripts. Nothing on a text page is selectable.
- **Every row is bounded**, because one Compose layout node cannot exceed 16,777,215 px. Long lines, paragraphs, code
  and tables are cut into bounded pieces.
- **A link leaves only after a warning, and the vault locks behind it.**
    - Only `http`/`https` addresses with a host and no hidden characters or backslashes can open; others are plain
      text.
    - The dialog shows the exact address and its site, and says the address leaves the vault and that opening it
      locks the vault. Cancel is the default.
    - Open goes through the `LinkOpener` seam, which re-checks the address. Once the platform confirms, the vault
      locks — backgrounding alone would not, since a browser can open in split screen.
    - Konsist forbids Compose's own link opening anywhere, and platform URL opening outside the link openers and the
      camera's Settings link. The browser is another app; we gain no permission or network code.

**Gallery, import and delete.**

- **Import** is batched through the `FilePicker` / `PhotoPicker` seams: Android's document and photo pickers, iOS's
  document picker opened **in place** (not `asCopy`), so no plaintext copy precedes encryption. Files encrypt one at a
  time; an unreadable file does not end the batch; a stop acts within a file (§4).
- **Delete originals** after import is offered only where the platform allows it, always with the disclosure (§10).
- **An item whose `enc_meta` will not open is shown as an unverifiable tile**, never dropped: hiding it would conceal
  tampering.
- **A tile with no preview shows its type badge.** Only images and videos get previews; a preview never fails an
  import. A PDF has no preview tile yet.
- **One item grid serves all, one album and unfiled** (§5.1); the listing is fixed when built, so a selection never
  spans two. The empty state says which of the three it is.
- **Delete** is the crypto-shred (§10), from the viewer or a selection, and asks first.

**Window protection — whole-app, not per screen.**

- Android sets `FLAG_SECURE` in `MainActivity.onCreate` (screenshots, recording, app-switcher thumbnail). iOS lays a
  blur over the window on `willResignActive`.
- Nothing opts out: the unlocked tree is vault content and the locked tree shows the recovery key, and a per-screen
  wrapper a new screen forgets is a silent leak.
- **iOS cannot block screenshots**; the threat model says so and no copy may imply otherwise. A screenshot warning is
  not built.
- **`FLAG_SECURE` does not stop Android's assist and autofill structures**, which go to other processes. Every window —
  the activity and each dialog and menu, through `core:designsystem`'s `ExcludeFromPlatformStructures` — excludes
  itself; Konsist fails the build otherwise. The cost (no password-manager fill) is in `THREAT_MODEL.md`.
- **The gallery's image loader has no disk cache** (a default Coil loader writes plaintext to disk). It is disabled
  twice and Konsist checks every loader. Its memory cache is emptied in the session teardown, beside the `tmp/` purge.

## 8. Unlock, session & lock lifecycle

1. Cold start → biometric or passphrase → unwrap MK → `VaultSession` holds MK in memory.
2. Lock → zero MK and key caches, purge `tmp/`, empty decrypted caches, close the catalog, end the session scope,
   replace the unlocked subtree.
3. Every screen with decrypted content requires a live session, by the shape of the API.

**Built.**

- **Cold open** (`VaultBootstrap` in `:app`) resolves the root, opens catalog and storage, and creates or unlocks the
  session fail-closed: the first error aborts, never a half-open vault.
- **The gate is structural.** The Decompose `RootComponent` has exactly two children, `Locked` and `Unlocked`, and
  `Unlocked` is constructed with a live session. A decrypted-content screen cannot exist outside that subtree.
  Pattern: [`engineering/PATTERNS.md`](./engineering/PATTERNS.md) §2.
- **Unlock is per-use biometric** (§3.1), with a passphrase fallback, forced after biometric re-enrollment.
- **Lock** runs on the Lock button and on background (Android `onStop`, ignoring configuration changes; iOS
  `didEnterBackground`).
- **One background does not lock at once: a system-UI handoff the app started.** Android's import pickers, export's
  save dialog and folder picker, and a share's chooser (with the notification prompt before it) are other activities,
  and locking would destroy the screen their result returns to.
    - The lock is deferred only while the handoff is outstanding and the screen is on.
    - A 2-minute watchdog covers an abandoned picker; it counts only awake time, so the screen turning off locks at
      once.
    - A share's pick then locks the vault itself (§9). Every other background locks at once (`THREAT_MODEL.md`
      invariants).
- **Long work belongs to the session, not a screen.** An import runs on the job the lock cancels first, so leaving the
  screen does not stop it but a lock does, before MK is zeroed. The lock does not wait: it runs on the UI thread, and
  the guarded source stops within a read. Pattern: [`engineering/PATTERNS.md`](./engineering/PATTERNS.md) §3.1.
- **Export is the exception**: it is modal and runs on its screen's scope, which the lock ends with the subtree (§9).

**Not built (Phase 1, next):** auto-lock after a configurable grace period (default 30 s) and on device lock, and
recovery-key **entry** on a fresh device (creation already shows the key). Manual check:
`docs/verification/session-gate-manual.md`.

## 9. File metadata scrubber

One engine, two entry points:

1. **On export** (built, on by default): cleaned as the bytes leave the vault, for Save to…, Share and Open in…, which
   share one dialog and one write.
2. **Standalone tool** (Phase 2): pick files → inspect → write a clean copy to a chosen place, with a before/after
   view. Never edits originals.

Cleaned today: JPEG, PNG, HEIC/HEIF, MP4/MOV/M4A. PDF, WebP, AVIF, Office and other formats leave as stored (Phase 2).
What cleaning removes and does not: `THREAT_MODEL.md` out-of-scope item 16.

### The engine (`:core:scrub`)

Pure Kotlin over a positioned source. **It never re-encodes**: it drops or overwrites metadata structures and leaves
picture and sound data byte for byte. **It holds nothing worth stealing** — Konsist keeps keys, vault objects, the
catalog and files out of it, so a bug in a parser of untrusted bytes has nothing in reach.

- **Two steps.** `Scrubber.plan` reads only the metadata structure and returns a `ScrubPlan` (ranges to drop,
  overwrite or insert, plus the categories removed), *not cleaned* (format not handled), or *couldn't clean* with a
  reason. `Scrubber.applying` returns a `ScrubbingSink` the whole file streams through; `finish()` refuses a file
  shorter than planned.
- **Recognised from the bytes**, never the name or type. ISO media by structure: a top-level `moov` is a movie, a
  `meta` with a picture handler is HEIF (unless AV1, i.e. AVIF).
- **JPEG.** Keeps the image segments, ICC, Adobe APP14 and a thumbnail-free JFIF. Drops other APPn (Exif, XMP, MPF,
  IPTC, vendors'), comments, and everything after the main image (gain maps, motion-photo video). Adds an
  orientation-only Exif when the picture was turned.
- **PNG.** Keeps image, transparency, colour/HDR, `bKGD`, `pHYs` and APNG chunks. Drops text chunks, `tIME` and unknown
  ancillary chunks. `eXIf` becomes orientation only, or goes.
- **HEIC/HEIF, in place** (offsets are absolute): `Exif` and XMP item data are overwritten at the same length;
  `irot`/`imir` kept; thumbnail and auxiliary items left. An unknown top-level box (a motion photo's `mpvd`, `uuid`) →
  couldn't clean.
- **MP4/MOV/M4A, in place**: user-data and metadata boxes become zeroed `free` boxes; header times are zeroed; the
  rotation matrix is kept. A timed metadata or GPS/sensor track, another `uuid` box, or an unknown top-level box →
  couldn't clean. Pixel phones write such a track into every video, so those are refused for now. Subtitle tracks and
  the encoder name are left.
- **Hostile input is bounded**: nesting at most 16 deep, at most 50,000 structures per file, at most 4 MiB read per
  block, stoppable between reads. A broken rule is *couldn't clean*, never a crash.
- **Tested against outside tools**: fixtures made by `exiftool`, `ffmpeg` and `sips`
  (`core/scrub/src/commonTest/fixtures/README.md`), with results from those tools and platform decoders.

### Export to a folder (`:feature:vault`, `:app`)

- **Entry:** the viewer's bottom bar (one item) or the gallery's selection (grid order). An item whose name will not
  open is counted, never written.
- **The dialog plans first**, through `openRange` — only the metadata a plan needs is decrypted. Plans (ranges and
  categories, no content) stay in the export, never in screen state.
    - It names what leaves and offers "Remove location and camera details" (on, this export only).
    - It lists what was found and the files that would leave as stored or couldn't be cleaned (Skip them by default,
      or export them as stored).
    - It always says the file leaves the vault unencrypted and keeps its name.
    - A lock while checking closes it.
- **Where it goes** — the `ExportPicker` seam returns an `ExportDestination`.
    - Android: one item → the save dialog (`CreateDocument`); several → the folder picker (`OpenDocumentTree`) and
      `createDocument` per file. Both run inside the picker handoff (§8).
    - iOS: a folder picker; each file created with `O_CREAT | O_EXCL`, a clash named " (1)".
- **The write streams, verified**: `openObject` (every tag, then the digest) → `ScrubbingSink` → the destination.
    - No `tmp/` stage, no whole-file buffer.
    - A failed check, stop, lock or I/O error deletes the file being written. After a failure the next file is tried;
      after a stop or lock none starts.
    - The result shows counts by outcome.
- **Modal and kept awake.** It holds its screen until the result; a lock ends it with the subtree, and the next unlock
  reports unfinished files as counts, never names.
- **Guarded by Konsist**: save and folder pickers only in the export (and iOS import) pickers; only the write creates a
  file in a destination.

### Share and "open in…" (`:feature:vault`, `:core:storage`, `:app`)

- **Entry.** The export dialog offers Share, and Open in… for one file; a viewer page that cannot show a file offers
  Open in…. Same planning, cleaning and choices as Save to….
- **What the dialog says:** a copy of each file goes to the app picked and is deleted about the chosen time after the
  pick (Android: 2, 5, 15 or 30 minutes, default 5, not remembered; iOS: when the sheet closes). It also says the vault
  locks once an app is picked, the app keeps what it receives, and for Open in… that edits do not come back.
- **Room first.** The planned total plus 64 MiB must fit, or nothing is written.
- **The same write, into a share.** The `ShareHandoff` seam gives a `PendingShare` (an `ExportDestination`) filled
  exactly like a folder, one copy per file in `shared/`. **All or nothing:** unless every planned file was written,
  every copy is deleted and nothing is handed over.
- **The hand-off.**
    - Android: a `FileProvider` serving only `shared/`, read-only; `ACTION_SEND`, `ACTION_SEND_MULTIPLE` or
      `ACTION_VIEW`; `Intent.createChooser` reports the pick. The chooser runs as a system-UI handoff (§8).
    - Android: resuming with no pick means dismissed. Home with the chooser up closes it, so the copies are deleted and
      the vault locks at once. A configuration change under the chooser is not counted as a stop.
    - iOS: `UIActivityViewController`; completed is a pick.
    - A pick hands the copies over and locks the vault. Nothing picked, a failure, a lock with the sheet up, or a pick
      after a lock hands nothing over and deletes the copies at once.
- **The keeper.** One `SharedCopiesKeeper` per process, owned by the root beside the session gate, because copies
  outlive the lock their pick causes.
    - At a pick it writes the deadline (the later of this share's and any earlier one).
    - It deletes copies at the deadline while the app runs, sparing shares still being written or waiting for a pick.
    - The vault's start applies the same rule (`deleteIfPast`), failing closed.
- **The countdown.** While copies exist, every screen, the lock screen included, shows "Shared copies are deleted in
  about *n* minutes" with Delete now. It names no file, type or count. Delete needs no key.
- **Android's wake and notification** — the app's only background work.
    - An inexact `setAndAllowWhileIdle` alarm to an unexported receiver deletes what is past due and sets the next.
    - Each alarm is set at the time left divided by 1.75, since Android may run it late by three quarters of its delay.
    - Standby, battery managers, force-stop and reboot can delay or drop it; the next start is the backstop.
    - With `POST_NOTIFICATIONS`, a silent low-importance notification says "Deleted at about *time*" with Delete now.
    - iOS needs neither: its copies go with the sheet, and the next start deletes what a killed app left.
- **Guarded by Konsist and tests**: file hand-off only in the two share sheets; background work only in the deletion
  wake; notifications only in the copies' notice; copies created only by the share's destination; the provider's
  paths limited to `shared/`. Nothing is logged about a share's files, folders or the app picked.

What a shared copy is and is not: `THREAT_MODEL.md` out-of-scope item 17.

## 10. Secure file shredder & additional security features

**Two honest modes, separate in the UI.** No multi-pass "DoD/Gutmann" option — on flash it is theatre, and we say so.

- **Vault items → crypto-shred (built, the default).** Destroy the wrapped DEK, then delete the ciphertext.
  Irreversible from the app once the row delete commits. Panic wipe = crypto-shred of the MK wraps.
- **External files → best-effort overwrite (Phase 2).** One random pass through write access the user granted, then
  delete, behind a **non-dismissable disclosure**: wear-levelling can keep old blocks; this reduces but cannot
  guarantee unrecoverability; full-disk encryption plus a factory reset is the only true erase.

**Crypto-shred, as built.**

- An item's wrapped DEK lives only in its row (the thumbnail key is inside `enc_meta`), so deleting the row is the
  shred. Object and thumbnail files are then deleted best-effort.
- Many items go in **one transaction**; the count reported is the count deleted.
- **`PRAGMA secure_delete = ON` on every connection** (it is per connection; iOS's driver has a writer and readers), so
  SQLite zeroes freed content. A test reads it back from each connection.
- **iOS runs WAL**, so every delete is followed by a `TRUNCATE` checkpoint, which copies zeroed pages back and empties
  the log. A reader mid-query can delay that until later writes overwrite the frames.
- **Android uses a `TRUNCATE` rollback journal**: a page's pre-image lives there only until commit.
- **What remains is the flash chip.** Wear-levelling can keep old blocks of the database, journal or log. Someone with
  a raw image **and** the passphrase or recovery key could in principle find an old wrapped key and its ciphertext;
  without them the wrapped key opens nothing. `THREAT_MODEL.md` states this limit, and no copy may claim more.

**Deleting an import's originals (built)** carries the same non-dismissable disclosure — it can only be answered.

- It is offered only where the owning platform allows: a picked document whose provider advertises delete (Google
  Drive does).
- Photo-library picks can never be deleted: Android's picker URIs are read-only, and iOS would need photo-library
  access the permission-less picker avoids. So no offer is the usual case, shown as nothing rather than a disabled
  control.
- It covers only files that landed in the vault, and the result is a count, since a provider may still refuse.

**Phase 2 security features (not built):**

- **Decoy vault:** a duress PIN unwraps an alternate MK′ over a separate catalog; the two are identical on disk.
- **Intruder log:** after N failed unlocks, a front-camera frame and timestamp, encrypted under MK, shown after the next
  real unlock.
- **Per-album passwords:** album KEK = HKDF(MK, album_salt, album_password), wrapping that album's DEKs.
  `albums.kek_variant` exists so this needs no migration (§5.1).
- **Panic wipe:** a confirmed gesture or duress variant zeroes and deletes all MK wraps.

## 11. Encrypted notes

Not built. Notes will be vault items (`kind = NOTE`, `text/markdown`) in the same `.dchm` container — no separate
crypto path. Title in `enc_meta`, body as the object; autosave re-encrypts the whole note (notes are small). Search
uses the listing scan of §5. The formatted view can reuse the viewer's Markdown drawing and link rules (§7).

## 12. Cloud backup (Phase 3, paid unlock) — design sketch

- Providers: the user's own Google Drive (app folder or visible folder — an ADR will decide) and iCloud Drive.
- The upload unit is `.dchm` chunks, so uploads resume by construction. The backup manifest is reserved in
  [`FORMAT.md`](./FORMAT.md) §4.
- Restore needs the **recovery key** (a new device has no hardware wrap), so the recovery-key wrap of MK ships in the
  manifest.
- We never run storage; OAuth tokens stay on the device. Store builds unlock it by one-time purchase; F-Droid builds
  are ungated. v1 has no network code at all (ADR-004).

## 13. Platform & policy compliance

- **Permissions** (allowlisted in `config/permissions-allowlist.txt`): camera, microphone (video), biometrics, and on
  Android 13+ notifications (optional; asked before a share, and refusing changes nothing else). Import uses the
  system photo pickers, which need no library permission.
    - The only background work is deleting shared copies, by an inexact alarm that needs no permission — no exact
      alarms, no foreground service, no boot receiver.
    - Camera hardware is declared *not required*, so a device without one still installs.
    - A permission a library adds (CameraX and Media3 bring network state) is removed in the manifest, not allowlisted.
    - **No** `INTERNET` (ADR-004), `MANAGE_EXTERNAL_STORAGE`, background location, accessibility service, usage
      access or overlay (ADR-001, ADR-002, ADR-003).
- **Apple export compliance:** standard algorithms, partly through non-OS libraries; review yearly, set
  `ITSAppUsesNonExemptEncryption`, and file the French ANSSI declaration if distributing in France.
- **Google Play:** no disguise icons; data-safety form "no data collected or shared".

## 14. Build, test, release

Process in [`engineering/TESTING.md`](./engineering/TESTING.md) and
[`engineering/RELEASE.md`](./engineering/RELEASE.md).

- CI (`pr.yml`): build, host and iOS tests, Konsist, Spotless, detekt, Kover floors, and **the format test vectors as a
  mandatory gate** ([`FORMAT.md`](./FORMAT.md) §7).
- **Old vaults always open** — release-blocking. A schema-migration upgrade test from every released version arrives
  after v1.0 (`migrationTest`, not wired yet).
- **Reproducible builds** are a target from v1.x (pinned toolchains, deterministic flags) — needed for F-Droid and for
  checking a store APK against the source.
- Release checklist: policy review, threat-model diff, format compatibility, migration tests, a permission audit that
  fails on `INTERNET`.
- [`SECURITY.md`](../SECURITY.md): disclosure process. Audit scope (Phase 4): `core:crypto`, `FORMAT.md` conformance,
  key lifecycle.

## 15. Repository layout

```
/                  LICENSE (GPLv3) · TRADEMARK.md · SECURITY.md · README.md · ROADMAP.md
├─ core/           model · crypto · storage · db · vault · scrub · designsystem · logging · testing
├─ feature/        vault · camera
├─ app/            composition root, platform seams, session gate; iOS "Shared" framework
├─ androidApp/     Android host
├─ iosApp/         SwiftUI host
├─ konsist/        architecture and security rules
├─ build-logic/    darkchamber.* convention plugins
├─ config/         permissions allowlist, commit scopes, detekt
├─ docs/           ARCHITECTURE · THREAT_MODEL · FORMAT · DESIGN · ADR/ · engineering/ · verification/
└─ .github/workflows/
```

ADRs in `docs/ADR/`: ADR-001 (no auto-encryption of other apps' photos), ADR-002 (no app lock), ADR-003 (no
sandboxing of other apps), ADR-004 (no `INTERNET` permission in v1).
