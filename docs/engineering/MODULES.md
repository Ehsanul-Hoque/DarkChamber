# Modules & Dependency Rules

> Part of the [Engineering Guide](./README.md).

## 1. Modularization strategy

DarkChamber is a multi-module Gradle project. Isolation is real (compile-time), not documentary.

| Category        | Modules                                                                                                                                          | Depends on                                | May be depended on by    |
|-----------------|--------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------|--------------------------|
| **App**         | `:app` (shared composition root), `:androidApp` (launcher), `:iosApp` (SwiftUI host)                                                             | everything (composition root)             | nothing                  |
| **Feature**     | `:feature:vault`, `:feature:camera`, `:feature:viewers`, `:feature:notes`, `:feature:scrubber`, `:feature:shredder`, `:feature:backup` (Phase 3) | `core:*`, other features' **`:api`** only | app                      |
| **Core**        | `:core:model`, `:core:crypto`, `:core:storage`, `:core:db`, `:core:vault`, `:core:scrub`, `:core:designsystem`, `:core:logging`, `:core:testing` | other `core:*` (acyclic)                  | features, app            |
| **Build logic** | `:build-logic`                                                                                                                                   | — (included build)                        | all modules (as plugins) |

### Core modules, by concern

- `core:model` — pure Kotlin domain types (`VaultItem`, `Album`, `Note`), MIME handling. Depends on nothing. It is also where a type shared by *all three* layers has to live: the listing filter (whole vault / one album / unfiled) is named here rather than in `core:db`, because the catalog is an `implementation` dependency of `core:vault` and a type declared there cannot reach a feature.
- `core:crypto` — the `.dchm` codec (normative spec: [`../FORMAT.md`](../FORMAT.md)), key hierarchy, KDF, DEK lifecycle, `CryptoEngine` interface wrapping `cryptography-kotlin`, `expect/actual SecureKeyStore` (Keystore/Secure Enclave). **The only module allowed to touch cipher primitives.**
- `core:storage` — app-private file layout, atomic writes, `tmp/` hygiene, thumbnail store. **The only module allowed to touch the vault's filesystem.** The one carve-out is the app module's platform boundary — the root resolver (`filesDir` / `NSDocumentDirectory`) and the iOS file picker, which reads a user-picked file at a security-scoped path that is outside the vault root and never written to. No feature module touches a filesystem API at all. *Built:* `VaultStorage(root: Path, fs = SystemFileSystem)` owns `objects/ thumbs/ keys/ tmp/` under an injected root, exposing:
    - object store — `writeObject`/`readObject`/`deleteObject`/`objectExists`, sharded, scoped atomic temp+`atomicMove`; and `openObjectReader` — an `ObjectReader` with the object's size and reads at any position, through a small `expect/actual` over `FileChannel` (Android) and `pread` (iOS), since kotlinx-io's sources only go forwards;
    - thumbnail store — `writeThumbnail`/… flat `.tdchm`;
    - key-blob store — `readKeyStore` (null-if-absent) / `writeKeyStore`;
    - tmp scratch — `useTempFile` (auto-delete) / `purgeTmp`;
    - the shared copies' area — `sharedCopies`: a share's plaintext copies at `shared/<share>/<random>/<name>` (`beginShare`, the share's `create`, `list`, `deleteAll`), their deadline (written atomically), `deleteIfPast` (the start-up rule: copies past their deadline, or with none or an unbelievable one, go — but for the shares named as still waiting) and `hasRoomFor` (the free space, through a small `expect/actual`, with 64 MiB to spare). `purgeTmp` does not touch it; [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §4 and §9.

    All ops return `Outcome`/`VaultError.Io` (no throws, nothing logged); depends on `core:model` + `kotlinx-io` only — **not `core:crypto`** (`.dchm` bytes flow through as opaque source/sink). Platform root-resolution + iOS `isExcludedFromBackup` live in the app module.
- `core:db` — SQLDelight schema (`.sq` files are the canonical DDL), drivers per platform, migrations. *Built:* schema v1 (`items`/`albums`/`audit_log`) generates `DarkChamberDatabase`; `CatalogStore(driver: SqlDriver)` is a thin `Outcome`-returning facade —
    - items — `upsertItem`/`getItem`/`listItems(filter)`/`deleteItem`/`countItems` + reactive `observeItems(filter): Flow`, where the filter is the three-case type from `core:model` (the unfiled case cannot be an id — `WHERE album_id = ?` never matches `NULL`), plus `updateItemAlbum(ids, albumId?)`, one write for a whole set inside a transaction, and `clearAlbumOnItems`;
    - albums — `upsertAlbum`/`getAlbum`/`listAlbums`/`deleteAlbum`, and the listing the album grid draws: one query joining each album to its item count and newest item, so neither is a stored field to keep correct; audit — `appendAudit`/`listAudit(limit)`;
    - `create(driver)` runs schema create/migrate **fail-closed** → `VaultError.Db`; every op catches driver failures → `Db`, no throw crosses.

    Columns are opaque encrypted BLOBs (`enc_meta`/`dek_wrapped`/`enc_name`/`enc_payload`) + sanctioned plaintext index columns only; rows carry ids + opaque blobs (never decrypted content). Depends on `core:model` + SQLDelight only — **not `core:crypto`** (field encryption composes above). The `DriverFactory` `expect/actual` (Android `AndroidSqliteDriver` / iOS `NativeSqliteDriver`) is the production seam; `Context` + `<root>/db/catalog.db` path resolution lives in the app module. `verifyMigrations` guards the committed v1 dump.
- `core:vault` — the compose-the-cores layer: the one module that joins `core:crypto` (session/codec), `core:storage` (objects), and `core:db` (catalog rows) into vault-object operations. *Built:* `VaultObjects(session, storage, catalog, codec, clock, random)` —
    - `importObject` — stream-encrypts a source into a `.dchm` object atomically, mints a per-object DEK, seals a minimal `enc_meta` ({name,mime}) under MK, writes the `items` row (fail-closed: a row failure deletes the object);
    - `openObject` — streams the container back to a sink; `openMeta` — reads {name,mime} from the row without touching the object;
    - `openRange` — a `RangeReader` over an object's plaintext: its length, known at open, and reads at any position that decrypt only the chunk each lands in, the key unwrapped per chunk and never held, at most two decrypted chunks kept and zeroed, every read checked against the session, and a count of chunks decrypted (a number only, for measuring). Import uses it to take a video's preview from the object it has just written, and the viewer's video and audio players stream through it;
    - `shredObject` — crypto-shreds (delete the row/DEK first, best-effort delete the bytes);
    - albums — `createAlbum`/`renameAlbum`/`deleteAlbum` (names sealed under MK like item metadata) and `observeAlbums`, which opens one small ciphertext per album and nothing per item; `assignItems(ids, albumId?)` files or unfiles a whole set in one write and reports how many rows actually changed. Deleting an album **keeps its items** — they become unfiled — and clears them *before* removing the album row; both the reason and the ordering are in [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §5.1, and the ordering is pinned by tests that inject a driver failure between the two writes. An import can name its destination album, so an item is filed as it is created rather than written unfiled and moved afterwards.
    - `observeItemCount(filter)` — a live count for the whole vault, the unfiled items or one album, read from the catalog's plaintext columns: it opens nothing, however many items or emissions (pinned by counting the crypto engine's opens).

    Everything is `Outcome`-typed and bounded-RAM (O(chunkSize)); depends on `core:model`+`crypto`+`storage`+`db` and imports **no cipher primitive** (`.dchm` bytes stay opaque, crypto stays behind `DchmCodec`/`VaultSession`).
- `core:scrub` — the metadata scrubber ([`../ARCHITECTURE.md`](../ARCHITECTURE.md) §9): removes what a photo, image or video says about where, when and with what it was made, without touching its picture or sound. Two steps over a `ScrubSource` (a file of known length, read at any position): `Scrubber.plan` reads only the metadata structure and answers *cleanable* (with a `ScrubPlan` — the byte ranges to drop, overwrite or insert, and the categories of detail they remove), *not cleaned* (a format it does not handle) or *couldn't clean* (with the reason); `Scrubber.apply` streams the whole file through a plan into a sink, in bounded memory, and `Scrubber.applying` does the same for a file pushed through it front to back (export's write, where the vault's whole-file read checks every chunk and the whole file as it streams). Formats are recognised from the bytes, never from a name or MIME type. **It holds nothing worth stealing**: it depends on `core:model` and kotlinx-io's source and sink types only — no `core:crypto`, `core:storage`, `core:vault` or `core:db`, no SQLDelight, no filesystem (a Konsist rule pins it) — so a defect in a parser of untrusted bytes has no key or path within reach, and the same engine serves export (which plans over the vault's `RangeReader`) and Phase 2's standalone scrubber. *Built:* JPEG, PNG and HEIC/HEIF photos and MP4/MOV/M4A movies (HEIF and movies cleaned in place, since their offsets are absolute), with limits on depth, part count and bytes read for untrusted input; fixtures are tool-made files (`src/commonTest/fixtures/`, each with its command) generated into the tests by the build. What each format keeps and drops: [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §9.
- `core:designsystem` — theme + tokens per [`../DESIGN.md`](../DESIGN.md), shared Compose components. *Built:* `DarkChamberTheme` (semantic color/type/shape/spacing/motion roles — consumers read roles, never raw hex — plus a Material 3 substrate mapped from the tokens) and the **`Aperture`** signature (the reserved full-circle unlock affordance, §7, also the camera's shutter), plus the icon set as Kotlin `ImageVector`s handed out through composables that take a theme role — the camera's marks among them (camera, close, the three flash states, switch camera, the torch on and off, the microphone on and off), the viewer's (back, details, delete) and the player's (play, pause, replay, rotation, brightness, volume and muted), copied unchanged from Material Symbols exports and pinned by exact path counts. Compose artifacts are re-exported as `api`, so every feature inherits one Compose version and declares none itself. Also **`Copy`**, the value every format object returns — a line named by its resource and arguments, resolved where it is drawn (`text()`) or elsewhere (`resolve()`) — and **`Numbers`**, the one place a number shown to a user is turned into digits ([`PATTERNS.md`](./PATTERNS.md) §6); it holds no strings of its own, and exports Compose's resources library because `Copy` carries its types. Applied via the `darkchamber.kmp.compose` convention plugin. Still ahead: Plex fonts.

    **Secure screens are not here.** `FLAG_SECURE` and the iOS snapshot blur are whole-app properties set by the platform hosts (`:androidApp`'s `MainActivity`, `:app`'s `MainViewController`), not per-screen wrappers: everything in the unlocked tree is vault content and the locked tree shows the recovery key, so there is nothing to opt out of, and a wrapper a new screen forgets to apply is a silent leak.
- `core:logging` — Kermit setup (see [`PATTERNS.md`](./PATTERNS.md) §4 — no Crashlytics, no remote anything). *Built:* `initLogging()` (Kermit + platform writer only) and `redactCause(VaultError): String` / `logVaultError(stage, error)` — the hard-rule-#4 boundary that reduces any `VaultError` to a content-free code (`Io`/`Db`/`Crypto.*`), never the carried cause message, a path, an id, or vault content — and `logMeasurement`, a line built only from a name and numbers, for measuring a player without logging what it plays.
- `core:testing` — test support, only ever a test dependency. *Built:* the Compose UI-test helpers — `UiTest`, the base class every UI test extends (an `expect`/`actual` class whose Android side carries Robolectric's runner, so one test in `commonTest` runs on the Android host and natively on the iOS simulator, while a module's other host tests stay plain JUnit); `setThemedContent` (the content inside `DarkChamberTheme`); `hasRole` and `onButton` (the button with exactly that label, enabled or not — never a title sharing its words); and `assertNoText` (no node shows the text, alone or inside a sentence); `ResourceTest`, the same base under the name a copy test that draws nothing uses; and a few fixture strings for `Copy`'s own resolver tests, in a public `Res` that only tests reach. It exports Compose's test API, and depends on `core:designsystem` for the theme. A module gets all of it by applying `darkchamber.compose.uitest`. Planned: shared fakes, test dispatchers and the format test-vector loaders. The picker fakes stay in `:feature:vault`'s tests, since they implement that feature's own seams and a core module may not depend on a feature.

### Feature modules

- `:feature:vault` — the gallery, import, the album surface, the viewer, delete, export and share. *Built:* a public `api` package — the component contracts and the state they render, the seams the app implements (pickers, image decoder, players and screen controls, PDF renderer, link opener, export picker and destination, the share's `ShareHandoff` and `PendingShare`), the shared `VaultExport` both screens offer (Save to…, Share, Open in…), the text page's public types (contents internal) — plus the factories `vaultGalleryComponent(...)`, `vaultAlbumsComponent(...)` and `vaultViewerComponent(...)`; everything else is `internal`. It depends on **`core:vault` only** for vault access: no cipher primitive, no filesystem API, no SQLDelight type is reachable from it. Export plans with `core:scrub` over `openRange` and writes through `openObject` into the destination, cleaning on the way (`ScrubbingSink`) — no file of its own, no `tmp/` stage; the root's not-saved record hears of a lock. A share is the same write into a `PendingShare`, all or nothing, then the hand-off; a pick locks the vault. Outside libraries: Coil (the gallery's loader, disk cache off) and `org.jetbrains:markdown` (a pure-Kotlin parser; the drawing is the feature's own Compose code — no web view or platform HTML engine). **It never navigates**: opening an album, the unfiled items, the camera or an item, and leaving an album that no longer exists, all leave through callbacks the host supplies at construction (an item opens with the grid's order and search, handed over in memory, and the viewer's back reports the item last viewed). Its copy is in its own `strings.xml`, chosen by `GalleryFormat` and `ViewerFormat`; the label for a name that will not open (`NameLabels`) is public, because the app shows it too and hands it to the camera. Single-module for now; the `api`/`impl` split (§2) happens when a second feature needs the contract, and the `internal` discipline makes that a folder move.

    Its `api` also exposes **`VaultThumbnail(itemId, imageLoader)`** — one item's encrypted preview, for a screen outside this feature that has only an id (the camera's last-shot tile). It draws through the loader it is handed, which must be the session's one loader, so no second cache of decrypted previews exists for the lock to miss; a preview that fails its integrity tag draws the same damaged mark a gallery tile does, and says so to a screen reader.
- `:feature:camera` — the private camera, photos and video. *Built:* a public `api` package — the **`CameraController` seam** the app implements per platform (an in-memory `capture`, a `record` into a file it is handed, the preview as a composable), the `ClipFiles` / `FreeSpace` seams, the component contracts, and the factories `cameraSession(...)` (built once per unlock) and `cameraComponent(...)`. Everything else is `internal`: the photo save path (in memory, its arrays zeroed on every path), the one-clip-at-a-time **video lane** and the per-screen **recorder** (see [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §6). It depends on **`core:vault` only** — not on `:feature:vault`; the last-shot thumbnail arrives from the host as a slot and a tap on it leaves through a callback with the item's id, and the label for an album name that will not open arrives as a `Copy`. Its copy is in its own `strings.xml`, chosen by `CameraFormat`; the names it stores a photo or clip under are not copy and never depend on the device's language. Two construction rules are the host's to keep: the vault comes from the session scope, and the `CameraSession` is built from the **session's feature scope, not the screen's**, so closing the camera lets a capture already taken finish while only a lock abandons one.

### Verification modules

- `:konsist` — a JVM test-only module holding the architecture rules (§4.2). No convention plugin: there is exactly one consumer, so it applies the Kotlin JVM plugin directly, and a `darkchamber.konsist` plugin would be indirection without a payoff.

### App modules

- `:app` — the shared **composition root** (built). It owns:
    - the Koin graph — `commonAppModule` + `androidMain`/`iosMain` platform modules binding every seam: the vault root, `SecureKeyStore`, `BiometricAuthenticator`, the catalog driver, the pickers, the thumbnail encoder, the camera (CameraX / AVFoundation: photos into memory, video only into the one `tmp/` file it is handed) and free space, the players and screen controls (Media3 / `AVPlayer`, reading only through the item's range reader), the export pickers and destinations (Android's save dialog or folder picker through the Storage Access Framework; iOS's folder picker and a security-scoped folder written by the app — never a `tmp/` stage), the PDF renderers (an anonymous memory file + `PdfRenderer` on Android 11+, CoreGraphics over `NSMutableData` on iOS — never a file) and the link openers (a browsable `VIEW` intent / `UIApplication.openURL`, each re-checking the address), and the share sheets (Android's chooser over a `FileProvider` serving only `shared/`; iOS's share sheet) with, on Android only, the deletion's inexact alarm and the shared copies' notification. The viewer's seams and the camera are resolved optionally — without one the page shows its badge or the camera reports itself unavailable — so a platform-module test asserts each platform binds the real one. The host hands the viewer the subtree's own lock, which it calls once an address has been opened. How each platform side behaves is in [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §6–§7;
    - the platform vault-root resolution — Android `filesDir` / iOS `Documents` + `isExcludedFromBackup`;
    - `VaultBootstrap` — the fail-closed cold-open (`createVault` / `unlock` / `unlockWithBiometric` / `enrollBiometric` / `probe`);
    - the session gate + first shared Compose UI — the Decompose `RootComponent` (`Locked | Unlocked`, `Unlocked` constructed with a live session), the `LockedComponent` state machine, the lock/create/recovery/unlock screens on `DarkChamberTheme`, the lock teardown + on-background lock, and the platform biometric authenticators (`BiometricPrompt` / `LAContext`), which take the prompt's title, reason and cancel label from the app's resources — `core:crypto`'s request carries only the crypto handle;
    - the shared copies' keeper — one per process, beside the session gate rather than inside it, since a share's copies outlive the lock its pick causes: it begins each share, keeps the deadline, gives up shares still waiting on a lock, deletes at the deadline, and tells the platform's wake and notice; the countdown band with Delete now on every screen, the lock screen included;
    - the copy of everything it draws — the lock screens, the unlocked bar, the leave and not-saved notices, the shared copies' band and notification, the biometric prompt — in its own `strings.xml`, chosen by `AppFormat` and `SharedCopiesFormat`;
    - the iOS surface — `iosMain` exports the **`Shared`** static umbrella framework (`export`s `core:model`/`core:crypto`/`core:db`) that `:iosApp` links, plus `MainViewController()` (the Compose gate host).

    Composes `core:crypto` **only via `CryptoEngine`/`SecureKeyStore`/`BiometricAuthenticator`** — no cipher primitive imported here — and adds no network dependency.
- `:androidApp` — thin launcher: `DarkChamberApp : Application` runs `initLogging()` + `startKoin { androidContext(this); modules(appModules()) }`; `MainActivity` is a **`FragmentActivity`** (required by `BiometricPrompt`) hosting the Decompose root via `retainedComponent` (session survives config changes, never persisted) + `RootContent`, and publishes itself to the `ActivityHolder` for the biometric prompt, the pickers (import's and export's), the screen controls and the link opener. Its manifest also declares the shared copies' `FileProvider` (not exported, by grant) and the receiver the deletion's alarm and the notification's Delete now arrive at (not exported). Only allowlisted permissions — `USE_BIOMETRIC` (+ legacy `USE_FINGERPRINT`), `CAMERA`, `RECORD_AUDIO` and `POST_NOTIFICATIONS`, with the camera and microphone hardware declared not required; a network-state permission a CameraX dependency brings in is removed in the manifest, as are the network-state and wake-lock permissions Media3 brings. No `INTERNET`.
- `:iosApp` — SwiftUI host importing `Shared.framework`; `ContentView` hosts `MainViewController()` (the shared Compose gate) via `UIViewControllerRepresentable`. An earlier diagnostic self-check probe was removed.

There is deliberately **no `core:network` in v1** — Phases 0–2 have zero network features, and v1 ships without the `INTERNET` permission (ADR-004). The module appears in Phase 3 alongside `:feature:backup`.

## 2. The api/impl split

A feature consumed by other features splits in two:

```
:feature:vault
  ├── api    → interfaces, exposed models, navigation contract (public surface)
  └── impl   → data/domain/presentation implementation (hidden)
```

**Rule:** feature A depends on `feature:B:api` when it needs B's models/contracts; only the app module depends on any `:impl`. Leaking an internal is a *compile error*, not a review nitpick. A leaf feature with no cross-feature consumers stays a single module until something needs it — don't split preemptively. (Likely first split: `:feature:vault:api`, since viewers, notes, and shredder all consume vault items.)

## 3. Feature-internal layers

```
feature/
├── data/            # repository impls; storage/db access via core:*
├── domain/          # use cases, models, repository interfaces — pure Kotlin
├── di/              # this feature's Koin module
└── presentation/    # MVI ViewModels + Compose screens + Decompose components
```

Direction: `presentation → domain ← data`; `domain` depends on nothing in the feature. DTOs/row types never escape `data`.

## 4. Enforcement

### 4.1 Compile-time (Gradle graph)

Cross-module isolation is enforced by what each `build.gradle.kts` declares. If a module doesn't declare a dependency, it cannot import from it — full stop.

### 4.2 Architectural (Konsist)

Konsist runs as JUnit tests in `:konsist` and asserts what the compiler can't. **Built:** the
security-invariant rules below, running in `pr.yml`'s enabled build job — ahead of the assemble, so a
hard-rule violation fails a PR in seconds rather than minutes. Layer/naming rules (use cases in
`..domain.usecase..`, DTOs confined to `..data..`) land with the rest of the quality tooling.

Six rules are denylists over production imports:

| Rule | Confined to | Guards |
|------|-------------|--------|
| Cipher primitives — `dev.whyoleg.cryptography`, `javax.crypto`, `java.security`, `org.bouncycastle`, `platform.CoreCrypto`, `platform.Security` | `core:crypto` | hard rule #2 |
| Networking — `java.net`, `javax.net`, `okhttp3`, `retrofit2`, `io.ktor`, `platform.Foundation.NSURL{Session,Request,Connection}`, `platform.Network` | nowhere | hard rule #3 / ADR-004 |
| Analytics & crash SDKs — Firebase, Crashlytics, Sentry, Amplitude, Mixpanel, AppsFlyer, GMS analytics | nowhere | hard rule #4 |
| Shared storage — `android.provider.MediaStore`, `android.os.Environment`, anything matching `*ExternalStorage*` | `core:storage` | hard rule #1 |
| The logger — `co.touchlab.kermit` | `core:logging` | hard rule #4 (redaction boundary) |
| What holds a key or a file — `core.crypto`, `core.storage`, `core.vault`, `core.db`, `app.cash.sqldelight`, `kotlinx.io.files` | forbidden **in** `core:scrub` (the inverse: everywhere else is unaffected) | hard rules #1, #2, #5 — a parser of untrusted bytes with no key or path within reach |

The rest read production source text, for hazards an import list cannot see:

- every image loader is built with its disk cache off (hard rule #1);
- every window the app opens — each activity, dialog, menu and sheet — keeps itself out of the platform's
  autofill and content-capture structures;
- no Android source declares a `PlatformContext` in the Koin graph (it recursed on launch once);
- the record of what did not get saved where it was going (into the vault, or out to an export's folder),
  kept above the session gate, holds counts, never content (hard rule #4);
- screen state in a feature names no decrypted-content type — no decoded picture, player, PDF page or
  decoded text, nor a call that produces one;
- nothing opens a web address except the confirmed link opener: Compose's `LinkAnnotation.Url`,
  `UriHandler`/`LocalUriHandler` and `openUri` appear nowhere in production code, since each opens an
  address with no confirmation and no lock; the platforms' own (`ACTION_VIEW` or its action name
  written out, `openURL`, `CustomTabsIntent`, `SFSafariViewController`) appear only in the two link
  openers, the iOS camera's link to the app's Settings page and Android's share sheet (Open in… views a
  shared copy). The Android opener builds its intent in a function private to its file, so the rest of
  the app can reach it only through the opener;
- only the export and the import pickers open a save or folder picker: `ACTION_CREATE_DOCUMENT`,
  `ACTION_OPEN_DOCUMENT_TREE` (by constant or action name), the `CreateDocument` / `OpenDocumentTree`
  result contracts, `UIDocumentPickerViewController` and `UIDocumentBrowserViewController` appear only in
  the two export pickers, the iOS file picker and the document-pick delegate it shares (hard rule #1 —
  plaintext leaves only through the export, after its dialog);
- only the export's write fills a destination: `ExportDestination`, `ExportFile`, `pickDestination`,
  `PendingShare` and `newShare` are named only in the export's and the share's own files, inside
  `:feature:vault` only the write calls a destination's `create`, and the platform calls that write into
  a picked place (`createDocument`, `openOutputStream`, `O_CREAT`, Foundation's file writers) appear only
  in the two folder destinations;
- the share's fences: handing a file to another app (`ACTION_SEND` and `ACTION_SEND_MULTIPLE` by
  constant or action name, `createChooser`, `EXTRA_STREAM`, `FileProvider`, `getUriForFile`,
  `ShareCompat`, `UIActivityViewController`, `UIDocumentInteractionController`) only in the two share
  sheets; work in the background (`AlarmManager`, `JobScheduler`, `WorkManager`, `BGTaskScheduler`) only
  in the shared copies' deletion wake; notifications only in the shared copies' notice; and creating a
  shared copy only in the share's destination. Beside them, tests hold the `FileProvider`'s paths to
  `shared/` alone and the manifest's permissions to the allowlist.

Two details that make these real rather than decorative:

- **Production is derived from the path** (`src/<sourceSet>/` where the set is `main` or ends in
  `Main`), not Konsist's own source-set notion, because KMP puts production code in
  `commonMain`/`androidMain`/`iosMain`. Test code is deliberately out of scope.
- **Every rule is an absence assertion**, so a scope that resolved to zero files would pass every
  one while checking nothing. A companion test asserts the scan reaches every module holding Kotlin
  sources and sees a meaningful number of imports — **a new module must be added to that list**, or
  the invariants silently do not cover it. A second test drives each denylist over synthetic import
  names to prove it matches its targets *and* stops at the right edge: `NSURLSession` is forbidden
  while `NSURL`, which the iOS vault root resolver needs, is not, and the Storage Access Framework is
  allowed because it is how the user hands us a file to import.

These make the [`THREAT_MODEL.md`](../THREAT_MODEL.md) invariants self-policing: violating "all crypto goes through `CryptoEngine`" or "plaintext never touches shared storage" fails CI.

**Copy stays in resources** ([`PATTERNS.md`](./PATTERNS.md) §6). A second set of source-text rules refuses words
written in Kotlin where a user reads or hears them, so a translation never needs a code change:

- **at a user-facing place, in every production module** — a literal with words, or any string template (a
  sentence glued from parts, which a translator cannot reorder), as a text's first argument; as a named argument,
  assignment or value the platform or we name for text (`text`, `contentDescription`, `stateDescription`,
  `onClickLabel`, `title`, `placeholder`, `localizedReason`, and ours ending `Label`, `Title`, `Message`,
  `Description`, …); in an accessibility action's label; in `Copy.Verbatim`, which passes user content through
  unread; in a platform prompt's builder; or held by a constant of the same file such a place reads. Every module
  is read because the biometric prompt's words once sat in `core:crypto`;
- **in a module that draws**, a function returning words written in Kotlin, directly or through a constant —
  except four named data files, each with its reason (the iOS picker's extension-to-MIME table; the camera's
  stored file names and their date patterns);
- **in a screen's package** (`ui`, `presentation`), words handed to a composable or type of ours, in any argument;
- **in a format object**, any function returning text rather than `Copy`.

Not copy: a glyph or an empty string (no letters, no template), an animation's `label` (a name for the tools),
an exception's message, an annotation's argument, `toString`. The rules read source text through a small lexer
that blanks comments and string contents first, so a rule never fires on the comment explaining it. Two guards
fail them if the scan stops finding the format objects or the user-facing places. **Known gaps:** words passed
to a lower-case call in a screen (`listOf("…")`) and a constant from another file are not traced.

## 5. build-logic & convention plugins

An included `:build-logic` build centralizes KMP/Compose/quality setup into convention plugins, so per-module `build.gradle.kts` files stay tiny:

```
build-logic/src/main/kotlin/
├── darkchamber.kmp.library.gradle.kts      # built — KMP targets + common deps
├── darkchamber.kmp.compose.gradle.kts      # built — kmp.library + Compose Multiplatform
├── darkchamber.kmp.feature.gradle.kts      # built — kmp.compose + Decompose/Koin/designsystem/logging
├── darkchamber.compose.uitest.gradle.kts   # built — opt-in: Compose UI tests on the Android host + iOS simulator
├── darkchamber.compose.resources.gradle.kts  # built — opt-in: the module's string resources and its Res class
├── darkchamber.android.application.gradle.kts   # built
└── darkchamber.quality.gradle.kts          # built — Spotless (ktlint) + detekt + Kover, uniform
```

`darkchamber.quality` is applied by `darkchamber.kmp.library` and `darkchamber.android.application`, by
`:konsist`, and by the root project for the build scripts outside any module. It formats with Spotless running
ktlint and the Compose rules (settings in the root `.editorconfig`), analyses with detekt (departures from the
defaults in `config/detekt/detekt.yml`, a baseline per module except `:core:crypto`), and — on every KMP library
module but `:core:testing` — measures coverage with Kover, each module gated at a floor set from what was
measured for it. The floors are one map in the plugin; [`TESTING.md`](./TESTING.md) §4–§5 has the numbers and
the reasons.

`darkchamber.compose.uitest` is applied by each module that has Compose UI tests, beside its
`darkchamber.kmp.*` plugin. It adds `:core:testing` to `commonTest`, gives the Android host test the merged
manifest and resources Robolectric reads (with the test activity's manifest, and Espresso 3.7.0 in place of
the 3.5.0 Compose's test library brings, which fails under Robolectric), and opts the test source sets into
Compose's experimental test API. A UI test is then a `commonTest` class extending `UiTest`.

`darkchamber.compose.resources` is applied by each module with copy of its own (`:app`, `:feature:vault`,
`:feature:camera`) and by `:core:testing` for its fixture strings. It turns on Android resources for the KMP
library target, adds Compose's resources library, generates the module's `Res` class in
`<module package>.resources` (internal, unless a module asks for a public one), and keeps those generated
accessors out of Kover. An opt-in rather than part of `darkchamber.kmp.compose`, so a Compose module without
copy of its own (`:core:designsystem`) gets no `Res` class and no resources it does not use.

There is deliberately **no `darkchamber.konsist` plugin**: `:konsist` is the single consumer of those
rules and applies the Kotlin JVM plugin directly.

`darkchamber.kmp.feature` also carries `-lsqlite3` in the native `linkerOpts`. Every feature reaches
the catalog transitively (`feature → core:vault → core:db`), whose native driver binds system sqlite3
by cinterop, and those linker options do not propagate across module boundaries — so the flag lives
in the plugin, solved once, rather than being rediscovered per feature.

```kotlin
// feature/vault/build.gradle.kts — complete file
plugins { id("darkchamber.kmp.feature") }

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:vault"))
        }
    }
}
```

## 6. Version catalog

Single source of truth: `gradle/libs.versions.toml`; Renovate keeps it current; **Gradle dependency verification** (see [`RELEASE.md`](./RELEASE.md) §6) pins hashes.

Key entries (versions to be captured at project setup — verify latest stable):

```toml
[versions]
kotlin = "…"
composeMultiplatform = "…"
cryptographyKotlin = "…"     # pinned EXACTLY; pre-1.0 — wrapped by CryptoEngine
sqldelight = "…"
koin = "…"
decompose = "…"
coil = "…"                    # Coil 3 KMP, custom encrypted Fetcher
media3 = "…"                  # Android decrypting DataSource
kermit = "…"
turbine = "…"
detekt = "…"
konsist = "…"
kover = "…"
buildkonfig = "…"             # build flavors (store vs F-Droid), no secrets

[libraries]
cryptography-core    = { module = "dev.whyoleg.cryptography:cryptography-core", version.ref = "cryptographyKotlin" }
# + provider artifacts per target (JDK / Apple / OpenSSL)
# Argon2: platform binding behind `expect fun argon2id(...)` — no common artifact assumed
# … (kotlin-test, coroutines, sqldelight, koin, decompose, coil, media3, kermit, turbine)
```

Deliberately absent vs. a typical KMP app: Ktor, any backend SDK, any analytics/crash SDK. Their absence is enforced by the catalog being the only allowed dependency source (Konsist/dependency-review flags direct coordinates).
