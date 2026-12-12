# DarkChamber — Project Roadmap

> *Encrypted vault & private camera. A camera obscura for the modern age: what enters the chamber leaves only when
> you say so.*

> **Status:** In development (Phase 1) · **Platforms:** Android & iOS · **Stack:** Kotlin Multiplatform + Compose
> Multiplatform · **License:** GPLv3 (app), trademark reserved · **Model:** free and open source, one-time purchase
> for cloud sync

---

## 1. Vision

A cross-platform, open-source app to encrypt, store and view private files — photos, videos, audio, PDFs, notes
and other documents — with modern, audited cryptography and zero data collection. Files from the built-in private
camera never touch shared storage unless the user exports them, so cloud services like Google Photos never see
them.

**Positioning:** *the open-source alternative to Keepsafe — local-first, one-time purchase, no ads, no trackers,
verifiable crypto.*

### Guiding principles

1. **Plaintext never touches shared storage — unless you export a file.** Decrypted data lives only in memory or
   app-private storage, and only as long as needed. The one way out is an export you ask for, to a place you pick,
   after a dialog that says what leaves.
2. **Zero knowledge by design.** We never see user files or keys. Cloud backup (Phase 3) encrypts on the device and
   uploads to storage the *user* controls.
3. **Honesty over marketing.** We do not promise what flash storage cannot deliver (e.g. guaranteed erasure of
   imported originals). Crypto-shredding, clearly explained, over "military-grade wiping."
4. **The free tier is a complete product.** No crippled basics. The paid unlock covers features with ongoing
   value or cost (cloud sync), never core security.
5. **Trust is the product.** Open source, reproducible builds, F-Droid, an eventual third-party audit.

### Explicit non-goals

- ❌ **No background auto-encryption of photos taken by other apps.** Infeasible on iOS; unreliable and
  Play-policy-hostile on Android (`MANAGE_EXTERNAL_STORAGE`). The private camera is our answer. See ADR-001.
- ❌ **No app-disguise / fake calculator icons.** Conflicts with Play's Misrepresentation policy and our
  trust-first brand.
- ❌ **No ads, no analytics SDKs, no trackers.** Ever. (At most, opt-in self-hosted crash reporting.)
- ❌ **No custom cryptographic primitives.** Standard algorithms via vetted libraries and OS hardware only.
- ❌ **No app-lock feature.** It needs the Accessibility / Usage-Access / overlay permissions, against our
  minimal-permission stance; OS vendors now ship it natively. See ADR-002.
- ❌ **No sandboxing of other apps.** Cross-app tracking is mostly server- and SDK-side; a sandbox can't stop it,
  and promising otherwise would be dishonest. See ADR-003.

---

## 2. Monetization & Licensing

| Component                                                                 | Model                                                                                            |
|---------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------|
| All local features (vault, camera, viewers, notes, scrubber, shredder)    | **Free forever**, on every store and F-Droid                                                     |
| Encrypted backup/sync to the user's own Drive/iCloud (Phase 3)            | **One-time purchase** (~$10–15) on Play/App Store                                                |
| Optional hosted zero-knowledge storage (Phase 5, only if there is demand) | Subscription priced on real storage costs                                                        |
| Donations                                                                 | Accepted (GitHub Sponsors / Liberapay / OpenCollective) — a bonus, never the plan                |
| License                                                                   | **GPLv3** for all app code; server code (if any) AGPLv3                                          |
| Trademark                                                                 | Name + logo excluded from the code license; separate trademark policy (Signal/Bitwarden pattern) |

F-Droid builds include everything, sync too (honor system, like Conversations). Store builds gate sync behind the
one-time purchase. Technical users can self-build; the store price buys convenience and support.

---

## 3. Release Phases

### Phase 0 — Foundation

Goal: a walking skeleton with the security core proven before any product UI.

> **Status: complete (2026-09).** Module detail: [`docs/engineering/MODULES.md`](./docs/engineering/MODULES.md).

- ✅ KMP project with core modules and CI on GitHub Actions (Android + iOS builds, tests).
- ✅ **Crypto core v1:** chunked AES-256-GCM streaming (the `.dchm` format, [`docs/FORMAT.md`](./docs/FORMAT.md)),
  envelope key hierarchy, Argon2id.
- ✅ Platform keystores behind the `SecureKeyStore` seam: Android Keystore (StrongBox where available), iOS
  Keychain.
- ✅ Catalog database (SQLDelight) with encrypted fields; encrypted thumbnail store.
- ✅ Format test vectors. (Property tests and fuzzing: planned, [`TESTING.md`](./docs/engineering/TESTING.md) §3.4.)

**Exit criteria ✅:** encrypt → kill app → relaunch → biometric unlock → stream-decrypt a 2 GB video, on both
platforms, with no plaintext written to disk.

### Phase 1 — MVP: Vault + Private Camera → **v1.0**

The complete free product. Everything here ships open source and free.

> **Status: in progress (2026-12).** The vault, camera, viewers, export and share are built. Next: settings and
> recovery-key entry, then the remaining quality and release tooling. Android is tested on hardware; iOS only on
> the simulator, so every iOS platform path is a pre-release gate. Device checklists, with the release-blocking
> lines marked: [`docs/verification/`](./docs/verification). Each feature's limits:
> [`docs/THREAT_MODEL.md`](./docs/THREAT_MODEL.md).

| Feature                                | Status | Notes                                                                                                                                                                                             |
|----------------------------------------|--------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Encrypted vault with albums            | ✅     | Import from photo and file pickers, in batches; albums as labels (one per item; deleting an album keeps its files); sort and search                                                               |
| **Private camera** (photo + video)     | ✅     | A photo never touches a file. A video passes through one app-private scratch file while recorded, then is deleted                                                                                 |
| In-app viewers                         | ✅     | Images, streaming video and audio, PDF (Android 11+, iOS), text, JSON, Markdown. In memory only; no web view; links leave only after a confirmation, which locks the vault                        |
| Delete                                 | ✅     | Crypto-shred: the item's key is destroyed                                                                                                                                                         |
| Basic **metadata scrubbing on export** | ✅     | Location, camera and date details removed by default from JPEG, PNG, HEIC/HEIF, MP4/MOV/M4A; other formats leave as stored, and the dialog says so                                                |
| Share and "open in…"                   | ✅     | One cleaned copy per file in app-private storage, handed to the app picked; the vault locks on the pick. Copies are deleted at a time the user chose (Android) or as the share sheet closes (iOS) |
| Screenshot & app-switcher protection   | ✅     | `FLAG_SECURE` on Android; obscured snapshot on iOS; windows kept out of autofill and content capture                                                                                              |
| **Import-time honesty dialog**         | ✅     | When deleting an original after import, explain flash-storage limits                                                                                                                              |
| Unlock: PIN + biometrics               | Partly | Passphrase and biometric unlock built; rate-limited PIN attempts not yet                                                                                                                          |
| **Recovery key** flow                  | Partly | Shown at setup with a plain warning that losing it loses the data; entering it (restore) not built yet                                                                                            |
| Settings, light theme                  | Next   |                                                                                                                                                                                                   |

**Exit criteria:** crash-free 4K video capture-to-vault; smooth seeking in encrypted video; recovery-key restore
verified on fresh installs; Play + App Store approval (export compliance declared).

### Phase 2 — Requested Utilities & Security Hardening → **v1.x**

| Feature                                      | Notes                                                                                                                                                                                                                                                    |
|----------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **File metadata scrubber** (standalone tool) | Inspect and strip EXIF/XMP/IPTC/GPS from images (and MP4 metadata) *without* importing to the vault. "Clean copy" output; before/after view. Reuses the export scrubber                                                                                  |
| **Encrypted notes**                          | Markdown notes as vault items (same format, `text/markdown`). Editor autosaves to the encrypted store only                                                                                                                                               |
| **Secure file shredder**                     | Two honest modes: (a) **crypto-shred** vault items (destroy the DEK — instant, irreversible); (b) best-effort overwrite + delete for external files, with an unavoidable note that flash wear-leveling may still allow recovery. No "DoD 7-pass" theater |
| Decoy / duress PIN                           | Opens a separate, plausible fake vault                                                                                                                                                                                                                   |
| Intruder selfie + break-in log               | After N failed unlocks (front camera, stored encrypted)                                                                                                                                                                                                  |
| Per-album passwords                          | Independent KEKs per album. **Not in v1**, and nothing in the album UI implies it: today an album is organisation, not a boundary. The catalog already records how an album is wrapped, so this needs no migration                                       |
| Panic wipe                                   | Long-press gesture / duress PIN variant → crypto-shred everything                                                                                                                                                                                        |
| Localization + accessibility                 | Bangla first. English copy already lives in string resources, so a translation is a resource file per module plus the iOS permission prompts. Locale-aware digits, dates and names. TalkBack/VoiceOver coverage                                          |

### Phase 3 — Encrypted Cloud Backup → **v2.0** 💰

The one-time-purchase unlock: encrypted backup/sync of the vault to **the user's own** Google Drive (Android + iOS)
and iCloud Drive (iOS), with their account. We run no servers and hold no keys.

- Ciphertext only: contents, file names and metadata are encrypted before leaving the device.
- Resumable, chunk-level upload and download (the large-video pain Keepsafe users report); delta sync; Wi-Fi-only
  and bandwidth controls.
- Multi-device restore via the recovery key.
- One in-app purchase; the F-Droid build ships it enabled.

**Exit criteria:** an interrupted 5 GB video upload resumes correctly; full-vault restore on a new device from the
recovery key alone.

### Phase 4 — Trust Milestones (parallel from Phase 2)

- **Reproducible builds** + published APK signatures; F-Droid inclusion.
- **Third-party audit** of `core:crypto` and the format (scoped to keep cost sane, e.g. Cure53 / Radically Open
  Security). Publish the report, fix everything, publish the fixes.
- Public threat model, security policy and a disclosure process in `SECURITY.md`.
- Community: Privacy Guides / r/privacy, transparent changelogs.

### Phase 5 — The Suite (post-v2, separate apps sharing the KMP core)

Separate, focused apps — not a permission-hungry mega-toolbox:

1. **TOTP/2FA authenticator** — encrypted export/import, optional sync via the Phase 3 engine.
2. **Standalone metadata scrubber** — the Phase 2 tool as its own small app.
3. **Encrypted notes** as a standalone app, if vault-notes usage justifies it.
4. Later, high bar: a password manager (only with audit budget). **Avoid:** VPN, browser, encrypted messaging.

---

## 4. Milestone Summary

| Milestone     | Target                                               | Paid?             |
|---------------|------------------------------------------------------|-------------------|
| v0.x internal | Crypto core proven on both platforms ✅              | —                 |
| **v1.0**      | Vault + private camera + viewers + recovery          | Free              |
| v1.x          | Scrubber, notes, shredder, decoy vault, intruder log | Free              |
| **v2.0**      | Encrypted backup to the user's own cloud             | One-time purchase |
| v2.x          | Audit published, reproducible builds, F-Droid        | —                 |
| Suite         | Authenticator app on the shared core                 | Free / TBD        |

## 5. Success Metrics

- Crash-free sessions > 99.5%; zero plaintext-on-shared-storage defects (P0 security bugs).
- v1: 10k installs through privacy-community reach; F-Droid listing live.
- v2: purchase conversion ≥ 2–3% of active users; support load mostly questions, not data-loss reports.
- Audit published with all criticals and highs resolved.

## 6. Top Risks

| Risk                                                                 | Mitigation                                                                                 |
|----------------------------------------------------------------------|--------------------------------------------------------------------------------------------|
| Recovery-key loss → data loss → 1-star reviews                       | Forced key backup at setup, a verification step, repeated warnings, optional printed sheet |
| Young KMP libraries (`cryptography-kotlin` pre-1.0, camera wrappers) | Pin versions, wrap behind our own interfaces, budget to fork/maintain                      |
| Store review friction (encryption export, background media)          | Declare export compliance early; no restricted permissions; a policy checklist per release |
| Vault-app clones on Play                                             | GPLv3 + trademark enforcement; brand kept out of the code license                          |
| Scope creep toward a mega-toolbox                                    | The non-goals above are binding; the suite = separate apps                                 |
