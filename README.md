# DarkChamber 📷🔒

> Long before photography, a *camera* was just a chamber: a dark, sealed room where images formed, seen by no one
> outside. DarkChamber brings that idea back — **a private camera and an encrypted vault in one. What enters the
> chamber leaves only when you say so.**

A Kotlin Multiplatform app for **Android** and **iOS** that encrypts, stores and views your private files — photos,
videos, audio, PDFs, notes and documents. Photos from the built-in camera never touch shared storage unless you
export them, so cloud services (Google Photos included) never see them.

**Free and open source (GPLv3). Local-first. No ads, no trackers, no accounts.** v1 ships with no `INTERNET`
permission, so you can check in the manifest that the app itself sends nothing anywhere. A file leaves the vault
only when you export it, to a place you pick — and if that place is a cloud folder, its provider uploads it.

> ⚠️ **Status: pre-release — not ready to protect real files yet.** Phase 1 (v1.0) is in progress. Built on
> Android and iOS: the [`.dchm` format](./docs/FORMAT.md) with [test vectors](./docs/format-test-vectors),
> biometric unlock, import, albums and search, the private camera, viewers, delete, export with metadata
> scrubbing, share / "open in…", and screenshot and autofill protection. Still to come before v1.0: settings
> and recovery-key entry. Android is tested on hardware; iOS so far only on the simulator. Details and limits:
> the
> [roadmap](./ROADMAP.md#phase-1--mvp-vault--private-camera--v10).

---

## ✨ What it does (v1)

- **Private camera** — photos and video go into encrypted, app-private storage. A photo goes from memory straight
  into the vault; a video passes through one app-private scratch file while it is recorded, then is deleted.
  Nothing reaches shared storage, so Google Photos has nothing to back up.
- **Encrypted vault** — import any file. Everything is encrypted with AES-256-GCM under hardware-backed keys
  (Android Keystore/StrongBox, iOS Keychain).
- **View without exposing** — viewers decrypt to memory: images, streaming video and audio with seeking, PDFs,
  text and Markdown (no web view). Anything else opens in another app through "open in…".
- **Export with metadata scrubbing** — to a folder you pick, after a dialog that says what leaves. Location, camera
  and date details are removed from photos and videos by default. The picture, name and size are not changed;
  formats it cannot clean leave as stored, and the dialog says so first.
- **Share and open in another app** — through a cleaned copy in app-private storage, deleted at a time you choose
  (Android) or as the share sheet closes (iOS). The app you pick keeps what it receives.
- **Honest deletion** — vault items are *crypto-shredded*: the key is destroyed, which cannot be undone. No
  "military-grade wipe" theater.
- **Later (see the [roadmap](./ROADMAP.md)):** encrypted notes, a standalone metadata scrubber, a shredder for
  files outside the vault, decoy vault. Then a paid one-time unlock for zero-knowledge backup to *your own* Google
  Drive/iCloud — we run no servers; the F-Droid build ships it free.

What we deliberately **don't** do, and why:
[no auto-encryption of other apps' photos](./docs/ADR/ADR-001-no-auto-encryption-of-other-apps-photos.md),
[no app lock](./docs/ADR/ADR-002-no-app-lock-feature.md),
[no sandboxing of other apps](./docs/ADR/ADR-003-no-app-sandboxing.md),
[no network access in v1](./docs/ADR/ADR-004-no-internet-permission-v1.md).

---

## 🔍 Verify, don't trust

A privacy app should be **checkable**, not just believable:

- **Open source (GPLv3)** — every line is here.
- **No `INTERNET` permission in v1** — enforced by the release pipeline; check the manifest yourself.
- **Public [threat model](./docs/THREAT_MODEL.md)** — what we defend against *and what we don't*. No claim promises
  more than it.
- **Specified [container format](./docs/FORMAT.md)** with committed test vectors — auditable and implementable by
  others.
- **Reproducible builds and F-Droid** are on the [roadmap](./ROADMAP.md).

## 🏗️ Architecture at a glance

**Local-first, app-private only.** Vault content lives in encrypted `.dchm` containers in app-private storage.
Plaintext exists only in memory, briefly in a private `tmp/` (wiped on lock), or in a share's short-lived copies.
The phone's own memory management may still write app memory to storage, which no app can prevent; the
[threat model](./docs/THREAT_MODEL.md) says what that means.

**Envelope encryption.** A random 256-bit master key is wrapped by a hardware-keystore key (biometric-gated), a key
derived from your passphrase (Argon2id), and your recovery key. It wraps per-file keys. Files are chunked
AES-256-GCM, which enables streaming, video seeking, resumable backup and instant crypto-shredding. Spec:
[`docs/FORMAT.md`](./docs/FORMAT.md). Modules: [`docs/ARCHITECTURE.md`](./docs/ARCHITECTURE.md).

| Concern           | Choice                                                                    |
|-------------------|---------------------------------------------------------------------------|
| Shared logic & UI | Kotlin Multiplatform + Compose Multiplatform                              |
| Cryptography      | `cryptography-kotlin` (AES-256-GCM) + Argon2id, behind our `CryptoEngine` |
| Key storage       | Android Keystore/StrongBox · iOS Keychain                                 |
| Local database    | SQLDelight (sensitive fields encrypted)                                   |
| Camera            | CameraX · AVFoundation                                                    |
| Media playback    | Media3/ExoPlayer · AVPlayer (custom decrypting sources)                   |
| DI / Navigation   | Koin · Decompose                                                          |
| Networking        | **None in v1** (ADR-004)                                                  |

---

## 📁 Project structure

- [`/androidApp`](./androidApp) — Android host (versioning, signing, `foss`/`store` flavors).
- [`/iosApp`](./iosApp) — iOS host (Xcode project).
- [`/app`](./app) — the shared app: composition root, session gate, platform seams.
- [`/core`](./core) and [`/feature`](./feature) — shared KMP modules. See
  [`docs/engineering/MODULES.md`](./docs/engineering/MODULES.md).
- [`/konsist`](./konsist) — architecture and security rules, run in CI.

## ▶️ Build and test

- **Android:** `./gradlew :androidApp:assembleFossDebug`
- **iOS:** open [`/iosApp`](./iosApp) in Xcode and run.
- **Tests:** `./gradlew testAndroidHostTest` (JVM/Android), `./gradlew iosSimulatorArm64Test` (iOS).

---

## 📚 Documentation

- [Roadmap](./ROADMAP.md) — phases, monetization and licensing, non-goals.
- [Architecture](./docs/ARCHITECTURE.md) — modules, storage layout, camera and viewer design.
- [Threat Model](./docs/THREAT_MODEL.md) — what we protect against, and what we don't. **Normative for every
  product claim.**
- [`.dchm` Format Spec](./docs/FORMAT.md) — the encrypted container, key hierarchy, test vectors.
- [Design System](./docs/DESIGN.md) — colors, type, shape, motion, and copy rules.
- [Engineering Guide](./docs/engineering/README.md) — modules, testing, Git workflow, CI/CD, releases. **Read before
  contributing.**
- [Knowledgebase](./docs/knowledgebase) — a from-zero primer on the crypto behind the app.
- [ADRs](./docs/ADR) — decisions and the reasons for them, including the refusals.
- [Security Policy](./SECURITY.md) — how to report a vulnerability (please not as a public issue).

## 🤝 Contributing

Read the [Engineering Guide](./docs/engineering/README.md) first. In short:

- **TDD** — tests first; per-module coverage floors in CI.
- **Conventional Commits, per commit** (`feat:`, `fix:`, `docs:`, …) — we merge, not squash; commits drive
  versioning. Install the hooks with `./gradlew installGitHooks`.
- **Quality gates** in CI — Spotless (ktlint), detekt, Konsist (incl. security rules), Kover, Compose UI tests.
  Run `./gradlew spotlessApply` before committing.
- **Security-sensitive PRs** (crypto, storage, format, session/lock) need the `security-review` label and must name
  the threat-model invariants they touch.
- **`main` is protected**; releases are tag-based and cut by hand.

## ⚖️ License & trademark

Code is licensed under **[GPLv3](./LICENSE)**. The **DarkChamber name and logo are not part of the code license** —
forks are welcome and must choose their own name. See [TRADEMARK.md](./TRADEMARK.md).

## 🕯️ A note of intention

Everyone has files that are simply *theirs* — and privacy shouldn't require trusting a stranger's promise.
DarkChamber exists so that the promise is checkable: a sealed chamber, with the seal visible to anyone who cares to
look.
