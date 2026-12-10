# DarkChamber — Project Roadmap

> *Encrypted vault & private camera. A camera obscura for the modern age: what enters the chamber leaves only when you say so.*

> **Status:** In development (Phase 1) · **Platforms:** Android & iOS · **Stack:** Kotlin Multiplatform + Compose Multiplatform
> **License:** GPLv3 (app), trademark reserved · **Model:** Free & open source, one-time purchase for cloud sync

---

## 1. Vision

A cross-platform, open-source app that lets anyone encrypt, store, and view private files — photos, videos, audio, PDFs, notes, and arbitrary documents — with modern, audited cryptography and zero data collection. Files captured with the built-in private camera never touch shared storage unless the user exports them, so cloud services like Google Photos never see them.

**Positioning statement:** *The open-source alternative to Keepsafe — local-first, one-time purchase, no ads, no trackers, verifiable crypto.*

### Guiding principles

1. **Plaintext never touches shared storage — unless you export a file.** Decrypted data exists only in memory or app-private storage, and only for as long as needed. The one way out is an export you ask for, to a place you pick, after a dialog that says what leaves.
2. **Zero knowledge by design.** We never see user files or keys. Cloud backup (Phase 3) encrypts client-side and uploads to storage the *user* controls.
3. **Honesty over marketing.** We do not promise what flash storage cannot deliver (e.g., guaranteed erasure of imported originals). Crypto-shredding, clearly explained, over snake-oil "military-grade wiping."
4. **The free tier is a complete product.** No crippled basics. Paid unlock covers features with ongoing value/cost (cloud sync), never core security.
5. **Trust is the product.** Open source, reproducible builds, F-Droid presence, eventual third-party audit.

### Explicit non-goals

- ❌ **No background auto-encryption of photos taken by other apps.** Infeasible on iOS, unreliable and Play-policy-hostile on Android (`MANAGE_EXTERNAL_STORAGE`). The private in-app camera is our answer.
- ❌ **No app-disguise / fake calculator icons.** Conflicts with Google Play Misrepresentation policy and our trust-first brand.
- ❌ **No ads, no analytics SDKs, no trackers.** Ever. (Opt-in, self-hosted crash reporting at most.)
- ❌ **No custom cryptographic primitives.** Standard algorithms via vetted libraries and OS hardware only.
- ❌ **No app-lock feature.** Requires the Accessibility/Usage-Access/overlay permission trio that contradicts our minimal-permission brand; OS vendors now ship this natively. See ADR-002.
- ❌ **No app sandboxing / isolation of other apps.** Cross-app tracking is overwhelmingly server-side and SDK-side; a sandbox can't stop it and promising otherwise would be dishonest. See ADR-003.

---

## 2. Monetization & Licensing

| Component                                                               | Model                                                                                                                                           |
|-------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------|
| All local features (vault, camera, viewers, notes, scrubber, shredder)  | **Free forever**, on every store and F-Droid                                                                                                    |
| Encrypted cloud backup/sync to user's own Drive/iCloud (Phase 3)        | **One-time purchase** (~$10–15) on Play/App Store                                                                                               |
| Optional hosted zero-knowledge storage (Phase 5, only if demand exists) | Subscription priced against real storage costs                                                                                                  |
| Donations                                                               | Accepted (GitHub Sponsors / Liberapay / OpenCollective) — treated as a bonus, never the plan                                                    |
| License                                                                 | **GPLv3** for all app code; server code (if any) AGPLv3                                                                                         |
| Trademark                                                               | App name + logo excluded from the open-source license; separate trademark policy (Signal/Bitwarden pattern) to keep clones from using our brand |

F-Droid builds include everything including sync (honor system, like Conversations). Store builds gate sync behind the one-time IAP. We expect and accept that technical users can self-build; the store price is convenience + support.

---

## 3. Release Phases

### Phase 0 — Foundation

Goal: a walking skeleton with the security core proven before any product UI.

> **Progress (2026-09): Phase 0 is complete.** The `.dchm` codec and key hierarchy (with committed test vectors),
> the storage layer, the encrypted catalog, `core:vault` composing them, and the app's session gate with biometric
> unlock and the lock lifecycle are built; the exit criteria below are met. Module detail is in
> [`docs/engineering/MODULES.md`](./docs/engineering/MODULES.md).

- KMP project scaffold: `core-crypto`, `core-storage`, `core-db`, `app` (Compose Multiplatform), CI on GitHub Actions (Android + iOS builds, unit tests).
- **Crypto core v1:** AES-256-GCM chunked streaming encryption/decryption (the `.dchm` container format — see docs/FORMAT.md), envelope key hierarchy, Argon2id KDF.
- Platform keystores wired behind the injected `SecureKeyStore` seam: Android Keystore (StrongBox where available), iOS Keychain — device-unlocked now, per-use biometric with a later phase.
- Vault metadata DB (SQLDelight) with encrypted fields; encrypted thumbnail store.
- Test vectors + property tests for the container format; round-trip fuzzing.

**Exit criteria:** encrypt → kill app → relaunch → biometric unlock → decrypt a 2 GB video by streaming, on both platforms, with plaintext never written to disk. ✅ *(the streaming encrypt/decrypt capability landed in `:core:vault`: bounded-RAM import + stream-decrypt, host/sim-tested at a configurable size with a 2 GiB opt-in + an on-device checklist; kill→relaunch→unlock proven earlier in Phase 0.)*

### Phase 1 — MVP: Vault + Private Camera → **v1.0**

The complete free product. Everything here ships open source and free.

> **Progress (2026-12): Phase 1 is under way — the vault, the private camera, the in-app viewers,
> export with metadata scrubbing and share / "open in…" are in place; session polish and settings are next.**
> What a build does today, on Android and iOS, and the limits it states rather than hides:
>
> - **Import** from the file and photo pickers in bounded memory, with a stop that lands within a file; a cloud
>   file waits for its download, and a stop throws away whatever arrives (the provider's own transfer carries on). Previews are sealed under their own keys. Deleting the
>   original is offered behind a disclosure of what flash storage can keep.
> - **Albums and browsing.** An album is a label: deleting one keeps its files, and an item is in one album at a
>   time. Order and search run on the rows on screen, because names are encrypted.
> - **The private camera.** A photo goes from memory into the vault — no file, no system library, no location. A
>   video passes through **one plaintext file in app-private storage** while recorded and encrypted, deleted on
>   every way out (a crash leaves it until the next start; deleted is not wiped).
> - **Viewers, in memory only:** photos decoded after the whole file verifies; video and audio streamed by byte
>   range with no cache or media session; PDFs read whole into memory (Android 11+, never a file); text and
>   Markdown drawn by our own code with no web view. A file that fails its integrity check shows nothing of
>   itself — a video or audio file that fails partway stops there and says so.
> - **Links** leave only after a dialog with the full address; once the browser has it, the vault locks.
> - **Delete** destroys the item's key; the threat model says what flash storage may still hold.
> - **Export** of one item or a selection to a folder you pick, after a dialog that says what leaves. Location,
>   camera and date details are removed from JPEG, PNG, HEIC and MP4/MOV/M4A by default (other formats leave as
>   stored, and the dialog says so); the picture itself, the name and the size are not changed. Each file is
>   verified as it streams out; a stop, a lock or a failure deletes the file being written (deleted, not wiped).
> - **Share and "open in…"** from the same dialog, cleaned the same way: each file becomes a **plaintext copy in
>   app-private storage**, handed to the app you pick; picking locks the vault. On Android the copies are deleted
>   about 2–30 minutes after the pick (your choice) — later if Android holds the app back, at the latest the next
>   time it opens — with a countdown and Delete now on every screen and in a notification; on iOS when the share
>   sheet closes. The app you pick keeps what it received, and edits made there do not come back.
> - **Nothing handed to the rest of the phone:** screenshot blocking on Android (iOS cannot block a screenshot — an
>   obscured snapshot only), and every window kept out of autofill and content capture, which the screenshot flag
>   does not cover (so a password manager cannot fill the passphrase).
>
> Still to come before v1.0: the settings screen and recovery-key entry, and the quality and release tooling. **Verified on Android hardware; iOS only on
> the simulator** — every iOS platform path is a pre-release gate. What automated tests cannot show has checklists
> in [`docs/verification/`](./docs/verification), with the release-blocking lines marked.

| Feature                                | Notes                                                                                                                                                                                               |
|----------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Encrypted vault with albums             | Import from gallery & file picker; batch import; albums as labels (one per item, deleting an album keeps its files); sort/search on encrypted metadata                                               |
| **Private camera** (photo + video)     | CameraX / AVFoundation → encrypting import → app-private storage. A photo never touches a file; a video passes through one app-private scratch file while it is recorded and encrypted, then is deleted |
| In-app viewers                         | Images (in-memory decode), video & audio (streaming decrypt by byte range via a Media3 DataSource / AVAssetResourceLoaderDelegate, no cache), PDF (whole into memory, verified first: an anonymous memory file + `PdfRenderer` on Android 11+, CoreGraphics on iOS; never a file), text, JSON and Markdown (drawn by our own code; HTML as source; no web view; links only after a confirmation, which locks the vault) |
| Share and "open in…"                   | From the export dialog, which says the file is leaving the vault: one cleaned copy per file in app-private storage, handed to the app picked (Android's chooser, read-only; iOS's share sheet), the vault locked on the pick, the copies deleted at a time the user chose (Android) or as the sheet closes (iOS), with a countdown and Delete now. Open in… for files the viewer cannot show (docx, zip and the rest); edits do not come back |
| Unlock: PIN + biometrics               | Hardware-backed; rate-limited PIN attempts                                                                                                                                                          |
| **Recovery key** flow                  | Forced at setup; brutal clarity that loss = permanent data loss                                                                                                                                     |
| Screenshot & app-switcher protection   | `FLAG_SECURE` on Android; obscured snapshot on iOS                                                                                                                                                  |
| **Import-time honesty dialog**         | When deleting an original after import, explain flash-storage recoverability limits                                                                                                                 |
| Basic **metadata scrubbing on export** | Strip location, camera and date details when a file is exported from the vault (default on): JPEG, PNG, HEIC/HEIF, MP4/MOV/M4A; other formats leave as stored and the dialog says so. Share and "open in…" use the same scrub |

**Exit criteria:** crash-free 4K video capture-to-vault; smooth scrubbing/seeking of encrypted video; recovery-key restore verified on fresh installs; Play + App Store approval (export compliance declared).

### Phase 2 — Requested Utilities & Security Hardening → **v1.x**

| Feature                                      | Notes                                                                                                                                                                                                                                                                           |
|----------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **File metadata scrubber** (standalone tool) | Inspect + strip EXIF/XMP/IPTC/GPS from images (and mp4 metadata atoms) *without* importing to the vault. "Clean copy" output; before/after metadata diff view. Doubles as a funnel feature                                                                                      |
| **Encrypted notes**                          | Markdown notes stored as first-class vault items (same container format, `text/markdown`). Editor with autosave to encrypted store only                                                                                                                                         |
| **Secure file shredder**                     | Two honest modes: (a) **crypto-shred** vault items (destroy DEK — instant, genuinely irreversible); (b) best-effort overwrite+delete for external files, with an unavoidable explanation that flash wear-leveling means recovery may still be possible. No "DoD 7-pass" theater |
| Decoy / duress PIN                           | Opens a separate, plausible fake vault                                                                                                                                                                                                                                          |
| Intruder selfie + break-in log               | After N failed unlocks (front camera, stored encrypted)                                                                                                                                                                                                                         |
| Per-album passwords                          | Independent KEKs per album. **Not built in v1**, and the album surface says nothing that implies it is: today every album's name is sealed under the master key like item metadata, and an album is organisation rather than a boundary. The catalog records which variant wrapped an album so that this can arrive without a migration |
| Panic wipe                                   | Long-press gesture / duress PIN variant → crypto-shred everything                                                                                                                                                                                                               |
| Localization + accessibility pass            | Bangla first. The English copy already lives in each module's string resources (Phase 1), so a translation is a resource file per module plus the iOS permission prompts — no Kotlin change; locale-aware digits, dates and name ordering arrive here. TalkBack/VoiceOver coverage |

### Phase 3 — Encrypted Cloud Backup → **v2.0** 💰

The one-time-purchase unlock. Client-side-encrypted backup/sync of the vault to **the user's own** Google Drive (Android+iOS) and iCloud Drive (iOS), using their account. We run no servers and hold no keys.

- Ciphertext-only upload: file contents, filenames, and metadata all encrypted before leaving the device.
- Resumable, chunk-level upload/download (the exact large-video pain point Keepsafe users complain about); delta sync; bandwidth/Wi-Fi-only controls.
- Multi-device restore via recovery key.
- Purchase: single IAP unlock; F-Droid build ships it enabled.

**Exit criteria:** interrupted 5 GB video upload resumes correctly; full-vault restore on a new device via recovery key alone.

### Phase 4 — Trust Milestones (parallel from Phase 2)

- **Reproducible builds** + published APK signatures; F-Droid inclusion.
- **Third-party audit** of `core-crypto` and the container format (scope-limited to keep cost sane, e.g. Cure53 / Radically Open Security). Publish the report, fix everything, publish the fixes.
- Public threat model + security policy + `SECURITY.md` with a disclosure process.
- Community: Privacy Guides / r/privacy engagement, transparent changelogs.

### Phase 5 — The Suite (post-v2, separate apps sharing the KMP core)

Separate, focused apps — not a permission-hungry mega-toolbox:

1. **TOTP/2FA authenticator** — encrypted export/import, optional encrypted sync via the same Phase-3 engine. (Authy-desktop refugees are still looking for a home.)
2. **Standalone metadata scrubber** — the Phase-2 tool as its own tiny app for reach.
3. **Encrypted notes** as a standalone app, if vault-notes usage justifies it.
4. Evaluate later, high bar: password manager (only with audit budget). **Avoid:** VPN, browser, encrypted messaging.

---

## 4. Milestone Summary

| Milestone     | Target                                               | Paid?        |
|---------------|------------------------------------------------------|--------------|
| v0.x internal | Crypto core proven on both platforms                 | —            |
| **v1.0**      | Vault + private camera + viewers + recovery          | Free         |
| v1.x          | Scrubber, notes, shredder, decoy vault, intruder log | Free         |
| **v2.0**      | Encrypted backup to user's own cloud                 | One-time IAP |
| v2.x          | Audit published, reproducible builds, F-Droid        | —            |
| Suite         | Authenticator app on shared core                     | Free / TBD   |

## 5. Success Metrics

- Crash-free sessions > 99.5%; zero plaintext-on-shared-storage defects (treated as P0 security bugs).
- v1: 10k installs via privacy-community organic reach; F-Droid listing live.
- v2: IAP conversion ≥ 2–3% of active users (typical for utility one-time purchases); support load dominated by questions, not data-loss reports.
- Audit published with all criticals/highs resolved.

## 6. Top Risks

| Risk                                                                 | Mitigation                                                                                           |
|----------------------------------------------------------------------|------------------------------------------------------------------------------------------------------|
| Recovery-key loss → user data loss → 1-star reviews                  | Forced key backup at onboarding, verification step, repeated warnings, optional printed-sheet export |
| Young KMP libraries (`cryptography-kotlin` pre-1.0, camera wrappers) | Pin versions, wrap behind our own interfaces, budget to fork/maintain                                |
| Play/App Store review friction (encryption export, background media) | Declare export compliance early; no restricted permissions; keep a policy checklist per release      |
| Vault-app clones on Play                                             | GPLv3 + trademark enforcement; brand kept out of the code license                                    |
| Scope creep toward mega-toolbox                                      | Non-goals list above is binding; suite = separate apps                                               |
