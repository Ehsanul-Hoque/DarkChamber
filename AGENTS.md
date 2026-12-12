# Guide for AI coding agents

## What this is

DarkChamber is a **Kotlin Multiplatform + Compose Multiplatform** app for Android and iOS: a **private camera +
encrypted vault** for photos, videos, audio, PDFs and notes. Shared logic **and** UI live in `:core:*` /
`:feature:*`. Platform hosts: `:androidApp` and `iosApp` (Xcode project, SwiftUI host).
Package root: `dev.ehsanfahad.darkchamber`.

**Current state.** Phase 0 (the vault core) is done. **Phase 1 is in progress.** Built: gallery, import, albums and
browsing, private camera (photo and video), viewers (image, video, audio, PDF, text, Markdown), delete, export with
metadata scrubbing, share / "open in…" through short-lived cleaned copies. Next: session polish and settings
(recovery-key entry, settings screen, light theme). `ROADMAP.md` has the status.

This file is a map. `docs/` says where things are going; the **code** says how they work.

**Modules** (full detail: `docs/engineering/MODULES.md` §1):

- `:core:model` — `VaultError` / `Outcome`.
- `:core:crypto` — the `.dchm` codec behind `CryptoEngine`, key hierarchy, `VaultSession`, keystore and biometric
  seams, format test vectors. **The only module that touches cipher primitives.**
- `:core:storage` — `VaultStorage`: objects, thumbnails, key blobs, `tmp/` (purged on lock), and `shared/` (a
  share's plaintext copies with a deadline; the lock does not touch it). No `core:crypto` dependency.
- `:core:db` — SQLDelight `CatalogStore`: encrypted blobs plus plaintext index columns. No `core:crypto` dependency.
- `:core:vault` — `VaultObjects`, the one place crypto, storage and db meet: streaming import/open/shred,
  `openRange`, albums, live listings.
- `:core:scrub` — the metadata scrubber (plan, then stream through the plan). Holds no key, vault object, catalog
  row or file (Konsist).
- `:core:designsystem` — theme roles, the `Aperture`, icons, `Copy`, `Numbers`, and
  `ExcludeFromPlatformStructures`: **every window the app opens, each dialog and menu included, must call it**
  (Konsist).
- `:core:logging` — Kermit plus the `VaultError` redaction boundary (hard rule 4).
- `:core:testing` — Compose UI-test helpers (`UiTest`) and `ResourceTest`.
- `:feature:vault` — gallery, import, albums, viewer, delete, export and share. Reaches the vault only through
  `core:vault`; navigates only through host callbacks.
- `:feature:camera` — the camera behind `CameraController`. Does not depend on `:feature:vault`.
- `:app` — composition root: Koin graph, every platform seam, the session gate, unlock and lock, and the keeper of
  shared copies. Hosted by `:androidApp` and `iosApp`.
- `:konsist` — architecture, **security-invariant** and copy rules.

**Copy.** Every user-facing line is a string resource in the drawing module's `composeResources/values/strings.xml`
(iOS permission prompts: `en.lproj/InfoPlist.strings`). English only so far. Format objects return `Copy`; never
write user-facing text in Kotlin — Konsist refuses it. See `docs/DESIGN.md` §11, `docs/engineering/PATTERNS.md` §6,
`docs/engineering/TESTING.md` §9.

**Tooling.** Wired: the `commit-msg` and `pre-commit` hooks (`./gradlew installGitHooks`;
`docs/engineering/WORKFLOW.md` §1), and `pr.yml` (`docs/engineering/RELEASE.md` §2). **Not wired yet:**
`migrationTest`; the `nightly` / `release` / `test-build` workflows stay `*.yml.disabled`. Check a Gradle task
exists before assuming it runs.

## Source of truth — read these first

- `ROADMAP.md` — phases, monetization/licensing, **binding non-goals**.
- `docs/ARCHITECTURE.md` — modules, storage layout, crypto, camera, viewers, session.
- `docs/THREAT_MODEL.md` — threats and **security invariants**. Normative: no code or copy may promise more.
- `docs/FORMAT.md` — normative `.dchm` spec, key hierarchy, versioning, test vectors.
- `docs/DESIGN.md` — tokens, the aperture, copy rules. UI uses `DarkChamberTheme` roles — never raw hex; the
  full-circle radius is only for aperture elements.
- `docs/engineering/` — MODULES, PATTERNS, TESTING, WORKFLOW, RELEASE. **Read before writing code.**
- `docs/ADR/` — decisions incl. refusals: ADR-001 no auto-encryption of other apps' photos; ADR-002 no app lock;
  ADR-003 no sandboxing; ADR-004 **no INTERNET permission in v1**.

## Hard security rules — never violate, never "helpfully" work around

If a task seems to need breaking one, stop and flag it.

1. **Plaintext never touches shared storage, except a file the user explicitly exports, to the folder they pick,
   after the export dialog.** Violation = P0, whatever the observed impact.
   - Decrypted data lives only in memory, app-private `tmp/` (wiped on lock), or — for a share — app-private
     `shared/`, for the time the user chose. No MediaStore writes, no external cache, no plaintext thumbnails.
   - Export streams from the vault's verified read straight into the user's destination — never through `tmp/`.
     Only the export's own files may open a save or folder picker or write there (Konsist).
   - Share and "open in…" use the same dialog and write: one short-lived cleaned copy per file, handed to the app
     the user picks, deleted at the chosen time. Only the share sheets hand files to another app; only the share's
     destination creates a copy (Konsist).
2. **All cryptography goes through `core:crypto` / `CryptoEngine`.** Never import cipher primitives
   (`dev.whyoleg.cryptography.*`, `javax.crypto.*`, CommonCrypto) elsewhere. Never invent crypto constructions —
   `docs/FORMAT.md` is the only sanctioned format; changing it needs a version bump + migration plan ("old vaults
   always open").
3. **No `INTERNET` permission, no network code, no `core:network` in v1** (ADR-004). No networking dependencies,
   analytics, crash SDKs or "phone home" of any kind. The release pipeline hard-fails on the permission.
4. **Logs never contain content** — no file names, note titles/bodies, album names, key material, passphrases, or
   plaintext from vault items. Only ids, sizes, event names, error codes. No Crashlytics or remote logging, ever.
   Domain-model `toString()` is redacted.
5. **Key material hygiene.** Raw MK/DEKs live only in the in-memory `VaultSession`; zeroize on lock; never persist,
   log, or pass through platform IPC.
6. **Honesty in UX copy.** The shredder, iOS screenshot behavior and import-original deletion have documented
   limits. No UI text, doc or store copy may promise more than `docs/THREAT_MODEL.md` allows.
7. **Permissions are allowlisted** (`config/permissions-allowlist.txt`). Adding one is a security-review change, not
   a convenience.

## Commands

```bash
./gradlew :androidApp:assembleFossDebug    # Android debug
./gradlew :androidApp:assembleFossRelease  # signed release APK (version from git tag)
./gradlew :androidApp:printVersion         # resolved versionName / versionCode
# iOS: open iosApp/ in Xcode and run

./gradlew testAndroidHostTest              # JVM/Android host tests, all modules (fast; run on every change)
./gradlew iosSimulatorArm64Test            # iOS tests (slow; CI runs them for core/feature changes)
./gradlew :konsist:test                    # architecture + security-invariant + copy rules (no top-level konsistTest)

./gradlew spotlessApply                    # auto-fix formatting (ktlint + Compose rules); run before committing
./gradlew spotlessCheck                    # fail on any formatting difference
./gradlew detekt                           # static analysis; per-module baselines, none in core:crypto
./gradlew koverVerify                      # per-module coverage floors (docs/engineering/TESTING.md §4)
```

- Flavors: `foss` (F-Droid/GitHub; release default) and `store` (Play; same as `foss` in v1, gains Play Billing in
  Phase 3). Task names include the flavor (`assembleStoreRelease`).
- `migrationTest` does **not** exist yet (arrives after v1.0).
- Coverage targets (core:crypto ~100%, domain 90%, overall 80%) are where the floors are headed; the floors are
  what CI enforces.
- Compose UI tests live in `commonTest`, extend `UiTest`, and find text through the screen's own format functions
  (`docs/engineering/TESTING.md` §8). Copy tests assert the literal English a user reads (§9).
- Versions live only in `gradle/libs.versions.toml`. `cryptography-kotlin` is pre-1.0 and pinned **exactly** — do
  not bump it casually.

## Architecture — the non-obvious parts

**`.dchm` container** (`docs/FORMAT.md`). Every encrypted object — file, note, thumbnail — is one chunked,
authenticated format: a 16-byte plaintext prelude bound as the header's AAD, an encrypted CBOR header, then 1 MiB
AES-256-GCM chunks whose AAD binds `file_id ‖ chunk_index ‖ is_last_flag`. Chunking enables streaming, video
**seeking** and resumable backup — never replace it with whole-file encryption.

**Envelope keys.** A random 256-bit master key (MK), wrapped three ways: hardware keystore, Argon2id(passphrase),
recovery key. MK wraps per-object DEKs. Keep these true: a password change re-wraps MK only; deleting a DEK **is**
deletion (crypto-shred); panic wipe = destroy the MK wraps; the recovery key is the only way in on a new device.

**The session gate is structural.** The Decompose root has two children, `LockedComponent` and
`UnlockedComponent`; the latter is *built with* a non-null `VaultSession`. Locking replaces the whole Unlocked
subtree. Never add a decrypted-content screen outside it. MVI `State` holds item **ids**, not decrypted bytes.

**Viewers decrypt to memory** — never a `tmp/` file, a disk cache or a web view. Nothing is shown before its
chunks verify. Markdown links leave only through the warning dialog and `LinkOpener`, which locks the vault.
Detail: `docs/ARCHITECTURE.md` §7.

**Export, share and "open in…"** (`docs/ARCHITECTURE.md` §9). The dialog plans each file through `openRange`, then
streams it through `openObject` (every chunk and the whole-file digest checked) into `core:scrub`'s
`ScrubbingSink` and on to the destination — no `tmp/` stage. Formats are recognised from bytes, never the name.
Share writes cleaned copies into `shared/`; a root-level keeper (outside the Unlocked subtree) deletes them at the
user's deadline, failing closed. Limits: `docs/THREAT_MODEL.md` out-of-scope items 16 and 17.

**Two honest shredder modes.** Vault items → crypto-shred (destroy the DEK). External files → one best-effort
overwrite **with a non-dismissable disclosure** about flash wear-leveling. No multi-pass "DoD" modes.

**Modules and DI.** Compile-time isolation, layers and the `api`/`impl` split are in `docs/engineering/MODULES.md`
§2–§4; Konsist enforces layers **and** the security confinement rules. Convention plugins (`darkchamber.*`) in
`build-logic` configure everything. Each feature owns its Koin module; `:app` is the composition root; no
`core:di`.

**Errors.** Typed results (`VaultError`), no exceptions across layers. `Crypto.IntegrityFailure` is never silently
retried or partly rendered — show it as possible tampering. `UnsupportedFormatVersion` leads to "update the app",
never a crash.

## Build and release

Details: `docs/engineering/RELEASE.md`.

- The version comes from git tags (CI's `-PversionName`/`-PversionCode` → nearest tag → `0.0.0`); never hardcode
  it, never read it from a file. R8 is off (TODO; must stay deterministic for reproducible builds).
- Signing comes from `local.properties` locally and injected properties on CI. **No keys in the repo.**
- Merging to `main` never releases. Releases are manual and tag-based; the pipeline hard-fails on `INTERNET`.
- There is no backend and no cloud environment. Phase 3 adds only the user's own Drive/iCloud.

## Conventions

- **TDD is mandatory** — tests first. Format test vectors (incl. negative ones) and, after v1, the migration gate
  are release-blocking.
- **Conventional Commits, per commit** (we merge, not squash): `feat:` (minor), `fix:`/`perf:` (patch),
  `feat!:`/`BREAKING CHANGE:` (major; minor while 0.x), `refactor:`/`docs:`/`test:`/`chore:`/`ci:`/`build:`/`style:`
  (no bump). It's `feat`/`docs`, **not** `feature`/`doc`. CI checks with `scripts/check-commits.sh`; scopes are in
  `config/commit-scopes.txt`.
- **`main` is protected** — reviewed PRs only. PRs touching `core:crypto`, `core:storage`, the format, key lifecycle
  or session/lock logic carry the `security-review` label and name the threat-model invariants they touch.
- **Never commit as an agent** — suggest a Conventional-Commit message for the maintainer to run.
- **Ask questions in plain chat — never `AskUserQuestion` or other interactive pickers.** They truncate long
  answers and code, and hide the other options once one is picked. For each question:
  - list every option;
  - tag the recommended one and say **why**;
  - include any code or preview inline.

  This keeps the question, the answer and every alternative in scrollback, so a decision can be revisited.
- **Dependency discipline** — new dependencies only via the version catalog, justified in the PR, GPLv3-compatible.
  Gradle dependency verification will reject unpinned artifacts once `gradle/verification-metadata.xml` lands.
