# Modules & Dependency Rules

> Part of the [Engineering Guide](./README.md). This file owns per-module detail: what each module holds, may
> depend on, and must not touch. How the modules work together (storage layout, the session, camera, viewers,
> export, share) is in [`../ARCHITECTURE.md`](../ARCHITECTURE.md).

## 1. Modularization strategy

A multi-module Gradle project. Isolation is real (compile-time), not documentary.

| Category         | Modules                                                                                                                                          | Depends on                                | May be depended on by    |
|------------------|--------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------|--------------------------|
| **App**          | `:app` (shared composition root), `:androidApp` (launcher), `:iosApp` (SwiftUI host)                                                             | everything                                | nothing                  |
| **Feature**      | built: `:feature:vault`, `:feature:camera`; planned: `:feature:notes`, `:feature:scrubber`, `:feature:shredder`, `:feature:backup` (Phase 3)     | `core:*`, other features' **`:api`** only | app                      |
| **Core**         | `:core:model`, `:core:crypto`, `:core:storage`, `:core:db`, `:core:vault`, `:core:scrub`, `:core:designsystem`, `:core:logging`, `:core:testing` | other `core:*` (acyclic)                  | features, app            |
| **Build logic**  | `:build-logic` (included build)                                                                                                                  | —                                         | all modules (as plugins) |
| **Verification** | `:konsist`                                                                                                                                       | —                                         | nothing                  |

**No `core:network` in v1** (ADR-004): the app ships without the `INTERNET` permission. It arrives in Phase 3 with
`:feature:backup`.

### Core modules, by concern

Every core module returns `Outcome` / `VaultError`; nothing throws across a module edge.

- `core:model` — pure Kotlin domain types, `VaultError` / `Outcome`. Depends on nothing.
    - A type all three layers share lives here. Example: the listing filter (whole vault / one album / unfiled),
      since `core:db` is an `implementation` dependency of `core:vault` and its types cannot reach a feature.
- `core:crypto` — the `.dchm` codec ([`../FORMAT.md`](../FORMAT.md)), key hierarchy, KDF, DEK lifecycle,
  `VaultSession`, the `CryptoEngine` interface over `cryptography-kotlin`, the `SecureKeyStore` and
  `BiometricAuthenticator` seams. **The only module that touches cipher primitives.**
- `core:storage` — `VaultStorage` over an injected root: `objects/`, `thumbs/`, `keys/`, `tmp/`, `shared/`.
  **The only module that touches the vault's filesystem.**
    - Atomic writes; positioned reads (`openObjectReader`, an `expect/actual` over `FileChannel` / `pread`).
    - `tmp/` scratch, purged on lock. `shared/` holds a share's copies and their deadline; `purgeTmp` does not
      touch it. Layout: [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §4 and §9.
    - Depends on `core:model` and kotlinx-io only — **not `core:crypto`**; `.dchm` bytes pass through opaque.
    - Carve-out: the app module's platform boundary — root resolution (`filesDir` / `Documents` +
      `isExcludedFromBackup`) and the iOS file picker, which reads a user-picked file outside the vault and never
      writes. No feature touches a filesystem API.
- `core:db` — SQLDelight; the `.sq` files are the canonical DDL. `CatalogStore` is a thin facade over items,
  albums and the audit log.
    - Columns are opaque encrypted blobs plus sanctioned plaintext index columns only; rows never hold decrypted
      content.
    - `create(driver)` creates or migrates **fail-closed**; `verifyMigrations` guards the committed schema dump.
    - Depends on `core:model` and SQLDelight only — **not `core:crypto`**. Drivers come through the
      `DriverFactory` `expect/actual`; the database path is resolved in the app module.
    - Catalog design: [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §5.
- `core:vault` — `VaultObjects`, the one place `core:crypto`, `core:storage` and `core:db` compose.
    - Streaming import, open and shred; `openRange` decrypts only the chunks a byte range touches; albums; live
      listings and counts. Bounded memory (O(chunk size)).
    - Imports **no cipher primitive**: crypto stays behind `DchmCodec` / `VaultSession`.
    - Pipeline and album ordering rules: [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §3.3 and §5.1.
- `core:scrub` — the metadata scrubber: `Scrubber.plan` reads only the metadata structure, then `apply` /
  `applying` stream the file through the plan. Formats are recognised from the bytes, never a name or MIME type.
    - **Holds nothing worth stealing** (a Konsist rule): depends on `core:model` and kotlinx-io's source and sink
      types only — no crypto, storage, vault, db, SQLDelight or filesystem. A bug in a parser of untrusted bytes
      has no key or path in reach.
    - The same engine serves export and Phase 2's standalone scrubber.
    - Formats and what each keeps or drops: [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §9. Fixtures:
      [`TESTING.md`](./TESTING.md) §3.3.
- `core:designsystem` — `DarkChamberTheme` (roles per [`../DESIGN.md`](../DESIGN.md), over a Material 3 substrate),
  the `Aperture`, the icons as `ImageVector`s, `ExcludeFromPlatformStructures`, `Copy` and `Numbers`
  ([`PATTERNS.md`](./PATTERNS.md) §6).
    - Re-exports Compose as `api`, so every feature gets one Compose version and declares none.
    - Holds no strings of its own.
    - **Screen protection is not here.** `FLAG_SECURE` and the iOS snapshot blur are whole-app, set by the
      platform hosts: a per-screen wrapper a new screen forgets is a silent leak.
- `core:logging` — Kermit and the hard-rule-4 boundary: `logVaultError` reduces a `VaultError` to a content-free
  code; `logMeasurement` logs only a name and numbers. No remote anything ([`PATTERNS.md`](./PATTERNS.md) §4).
- `core:testing` — test support, only ever a test dependency: `UiTest`, `ResourceTest`, `setThemedContent`,
  `onButton`, `hasRole`, `assertNoText`, and fixture strings for `Copy`'s tests. Applied through
  `darkchamber.compose.uitest`; usage in [`TESTING.md`](./TESTING.md) §8–§9.
    - Fakes of a feature's own seams stay in that feature's tests: a core module may not depend on a feature.

### Feature modules

Both built features share these rules:

- **Vault access only through `core:vault`** — no cipher primitive, filesystem API or SQLDelight type is reachable.
- **Public surface = factories + the `api` package**; everything else is `internal`, so a later `api`/`impl`
  split (§2) is a folder move.
- **They never navigate**: they leave through callbacks the host supplies.
- **Copy** lives in the module's own `strings.xml`, chosen by its format objects.

Per module:

- `:feature:vault` — gallery, import, albums, browse, the viewer, delete, export and share.
    - `api`: component contracts and their state, the seams the app implements (pickers, image decoder, players
      and screen controls, PDF renderer, link opener, export picker and destination, `ShareHandoff`,
      `PendingShare`), and `VaultThumbnail` for a screen outside the feature that has only an id.
    - Factories: `vaultGalleryComponent`, `vaultAlbumsComponent`, `vaultViewerComponent`.
    - `VaultThumbnail` draws only through the session's one image loader, so no second decrypted cache escapes
      the lock.
    - Outside libraries: Coil (disk cache off) and `org.jetbrains:markdown` (parser only; drawing is our own
      Compose code).
    - Export and share: [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §9.
- `:feature:camera` — the private camera, photos and video. **Does not depend on `:feature:vault`**: the last-shot
  tile arrives as a slot, a tap leaves as a callback with the id.
    - `api`: the `CameraController` seam (in-memory `capture`, `record` into a file it is handed, the preview),
      `ClipFiles`, `FreeSpace`, the component contracts.
    - Factories: `cameraSession` (once per unlock) and `cameraComponent`.
    - Host rule: build the `CameraSession` from the **session's feature scope, not the screen's**, so closing the
      camera lets a taken shot finish and only a lock abandons it.
    - Stored file names are not copy and never depend on the device's language.
    - Design: [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §6.

### Verification modules

- `:konsist` — a JVM test-only module holding the rules of §4.2. It applies the Kotlin JVM plugin directly (one
  consumer, so no convention plugin).

### App modules

- `:app` — the shared **composition root**:
    - the Koin graph — `commonAppModule` plus a platform module per target, binding every seam (keystore,
      biometrics, catalog driver, pickers, camera, players, export destinations, PDF renderers, link openers,
      share sheets). Platform behaviour: [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §6–§7, §9;
    - optional seams (viewer, camera) fall back to a badge or "unavailable", so a test asserts each platform binds
      the real one;
    - `VaultBootstrap`, the fail-closed cold-open;
    - the session gate (`RootComponent`: `Locked | Unlocked`), the lock screens, the lock lifecycle and the
      platform biometric prompts (their words come from `:app`'s resources);
    - the shared copies' keeper, beside the gate since copies outlive the lock their pick causes;
    - the iOS surface: the `Shared` framework and `MainViewController()`.
    - Reaches `core:crypto` **only through `CryptoEngine` / `SecureKeyStore` / `BiometricAuthenticator`**; no
      network dependency.
- `:androidApp` — thin launcher: `DarkChamberApp` runs `initLogging()` and `startKoin`; `MainActivity` is a
  **`FragmentActivity`** (for `BiometricPrompt`) holding the root via `retainedComponent` (never persisted).
    - The manifest declares the shared copies' `FileProvider` and the deletion receiver, both not exported.
    - **Permissions only from `config/permissions-allowlist.txt`.** Permissions libraries add (network state,
      wake lock) are removed in the manifest. No `INTERNET`.
- `:iosApp` — SwiftUI host; `ContentView` shows `MainViewController()` through `UIViewControllerRepresentable`.

## 2. The api/impl split

A feature consumed by other features splits in two:

```
:feature:vault
  ├── api    → interfaces, exposed models, navigation contract (public surface)
  └── impl   → data/domain/presentation implementation (hidden)
```

**Rule:** feature A depends on `feature:B:api` for B's models and contracts; only the app module depends on any
`:impl`. Leaking an internal is a compile error. A feature with no cross-feature consumer stays one module — don't
split early. Both built features are single modules today (likely first split: `:feature:vault:api`).

## 3. Feature-internal layers

```
feature/
├── data/            # repository impls; storage/db access via core:*
├── domain/          # use cases, models, repository interfaces — pure Kotlin
├── api/             # the public surface
└── presentation/    # Decompose components (the state holders) + Compose screens
```

Direction: `presentation → domain ← data`; `domain` depends on nothing else in the feature. Row types never
escape `data`. A feature that owns a Koin module keeps it in `di/` ([`PATTERNS.md`](./PATTERNS.md) §1).

## 4. Enforcement

### 4.1 Compile-time (Gradle graph)

A module can import only what its `build.gradle.kts` declares.

### 4.2 Architectural (Konsist)

Konsist runs as JUnit tests in `:konsist` (`./gradlew :konsist:test`), first in `pr.yml`'s `build` job, so a
hard-rule violation fails a PR in seconds. **Not yet:** layer and naming rules.

**Import denylists** over production code:

| Rule | Confined to | Guards |
|---|---|---|
| Cipher primitives — `dev.whyoleg.cryptography`, `javax.crypto`, `java.security`, `org.bouncycastle`, `platform.CoreCrypto`, `platform.Security` | `core:crypto` | hard rule 2 |
| Networking — `java.net`, `javax.net`, `okhttp3`, `retrofit2`, `io.ktor`, `platform.Foundation.NSURL{Session,Request,Connection}`, `platform.Network` | nowhere | hard rule 3 / ADR-004 |
| Analytics & crash SDKs — Firebase, Crashlytics, Sentry, Amplitude, Mixpanel, AppsFlyer, GMS analytics | nowhere | hard rule 4 |
| Shared storage — `android.provider.MediaStore`, `android.os.Environment`, `*ExternalStorage*` | `core:storage` | hard rule 1 |
| The logger — `co.touchlab.kermit` | `core:logging` | hard rule 4 |
| What holds a key or a file — `core.crypto`, `core.storage`, `core.vault`, `core.db`, `app.cash.sqldelight`, `kotlinx.io.files` | forbidden **in** `core:scrub` | hard rules 1, 2, 5 |

**Source-text rules**, for hazards an import list cannot see:

- every image loader has its disk cache off (hard rule 1);
- every window the app opens — each activity, dialog, menu and sheet — keeps out of the platform's autofill and
  content-capture structures (`ExcludeFromPlatformStructures`);
- no Android source declares a `PlatformContext` in the Koin graph;
- the not-saved record above the session gate holds counts, never content (hard rule 4);
- a feature's screen state names no decrypted-content type (decoded picture, player, PDF page, decoded text) nor
  a call that makes one;
- **only the confirmed link opener opens a web address**:
    - Compose's `LinkAnnotation.Url`, `UriHandler` / `LocalUriHandler` and `openUri` appear nowhere;
    - the platforms' own (`ACTION_VIEW`, `openURL`, `CustomTabsIntent`, `SFSafariViewController`) appear only in
      the two link openers, the iOS camera's link to Settings and Android's share sheet;
- **only the export and import pickers open a save or folder picker** (`ACTION_CREATE_DOCUMENT`,
  `ACTION_OPEN_DOCUMENT_TREE`, `CreateDocument` / `OpenDocumentTree`, `UIDocumentPickerViewController`,
  `UIDocumentBrowserViewController`) — hard rule 1;
- **only the export's write fills a destination**: `ExportDestination`, `ExportFile`, `pickDestination`,
  `PendingShare` and `newShare` are named only in the export's and the share's files; the platform writes into a
  picked place (`createDocument`, `openOutputStream`, `O_CREAT`, Foundation's file writers) only in the two
  folder destinations;
- **the share's fences**:
    - handing a file to another app (`ACTION_SEND[_MULTIPLE]`, `createChooser`, `EXTRA_STREAM`, `FileProvider`,
      `getUriForFile`, `ShareCompat`, `UIActivityViewController`, `UIDocumentInteractionController`) only in the
      two share sheets;
    - background work (`AlarmManager`, `JobScheduler`, `WorkManager`, `BGTaskScheduler`) only in the shared
      copies' deletion wake; notifications only in their notice;
    - creating a shared copy only in the share's destination;
    - tests hold the `FileProvider`'s paths to `shared/` and the manifest's permissions to the allowlist.

**What keeps the rules honest:**

- **Production is derived from the path** (`src/<set>/` where the set is `main` or ends in `Main`), because KMP
  puts production code in `commonMain` / `androidMain` / `iosMain`. Test code is out of scope.
- **Every rule asserts an absence**, so an empty scan would pass everything. A companion test asserts the scan
  reaches every module with Kotlin sources — **add a new module to that list**, or the rules do not cover it.
- Another test drives each denylist over synthetic names to prove its edges: `NSURLSession` is refused but `NSURL`
  (the iOS root resolver needs it) is not; the Storage Access Framework is allowed (it is how a user hands us a
  file to import).

**Copy stays in resources** ([`PATTERNS.md`](./PATTERNS.md) §6). Konsist refuses words written in Kotlin where a
user reads or hears them:

- **at a user-facing place, in every production module** — a literal with words, or any string template:
    - as a text's first argument;
    - as an argument, assignment or value named for text (`text`, `contentDescription`, `stateDescription`,
      `onClickLabel`, `title`, `placeholder`, `localizedReason`, and ours ending `Label`, `Title`, `Message`,
      `Description`, …);
    - in an accessibility action's label, in `Copy.Verbatim`, or in a platform prompt's builder;
    - in a same-file constant such a place reads;
- **in a module that draws** — a function returning words, directly or through a constant (four named data files
  are exempt, each with its reason);
- **in a screen's package** (`ui`, `presentation`) — words handed to a composable or type of ours;
- **in a format object** — any function returning text rather than `Copy`.

Not copy: a glyph or empty string, an animation's `label`, an exception's message, an annotation's argument,
`toString`. A small lexer blanks comments and string contents first, so a rule never fires on the comment
explaining it. Two guards fail the rules if the scan stops finding format objects or user-facing places.
**Known gaps:** words passed to a lower-case call in a screen (`listOf("…")`) and constants from another file.

## 5. build-logic & convention plugins

The included `:build-logic` build holds the convention plugins, so module build files stay tiny:

| Plugin                            | Does                                                                                         |
|-----------------------------------|----------------------------------------------------------------------------------------------|
| `darkchamber.kmp.library`         | KMP targets and common deps; the core modules                                                |
| `darkchamber.kmp.compose`         | `kmp.library` + Compose Multiplatform; the core modules that draw                            |
| `darkchamber.kmp.feature`         | `kmp.compose` + Decompose, Koin, designsystem, logging; every `:feature:*`                   |
| `darkchamber.compose.uitest`      | opt-in: Compose UI tests on the Android host and the iOS simulator                           |
| `darkchamber.compose.resources`   | opt-in: the module's string resources and its `Res` class                                    |
| `darkchamber.android.application` | the Android app: SDK levels, flavors, signing, version ([`RELEASE.md`](./RELEASE.md) §3, §9) |
| `darkchamber.quality`             | Spotless (ktlint), detekt, Kover                                                             |

- **`darkchamber.quality`** is applied by `kmp.library`, `android.application`, `:konsist` and the root project.
  Kover runs on every KMP library module except `:core:testing`, each gated at its own floor; the floors are one
  map in the plugin ([`TESTING.md`](./TESTING.md) §4–§5).
- **`darkchamber.compose.uitest`** adds `:core:testing` to `commonTest`, the merged manifest and resources
  Robolectric reads, Espresso 3.7.0 (Compose's 3.5.0 fails under Robolectric) and the experimental test API
  opt-in.
- **`darkchamber.compose.resources`** is applied by each module with its own copy (`:app`, `:feature:vault`,
  `:feature:camera`) and by `:core:testing`. It generates `Res` in `<module package>.resources` (internal unless
  asked) and keeps the accessors out of Kover. Opt-in, so a Compose module without copy gets no `Res`.
- **`darkchamber.kmp.feature` carries `-lsqlite3`** in the native `linkerOpts`: every feature reaches the native
  SQLite driver through `core:vault → core:db`, and linker options do not cross module edges.
- No `darkchamber.konsist` plugin: `:konsist` is the only consumer.

```kotlin
// feature/vault/build.gradle.kts, abridged
plugins {
    id("darkchamber.kmp.feature")
    id("darkchamber.compose.uitest")
    id("darkchamber.compose.resources")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:vault"))
            implementation(project(":core:scrub"))
        }
    }
}
```

## 6. Version catalog

- **One source of truth:** `gradle/libs.versions.toml`. Never hardcode a version in a build file.
- **`cryptography-kotlin` is pinned exactly** (pre-1.0, behind `CryptoEngine`); detekt is a pinned pre-release
  ([`TESTING.md`](./TESTING.md) §5). The catalog's comments give each pin's reason.
- **New dependencies** come only through the catalog, justified in the PR, GPLv3-compatible.
- **Deliberately absent:** Ktor, any backend SDK, any analytics or crash SDK (Konsist refuses their imports, §4.2).
- **Not yet:** Gradle dependency verification (`gradle/verification-metadata.xml`, [`RELEASE.md`](./RELEASE.md)
  §6) and automated update PRs.
