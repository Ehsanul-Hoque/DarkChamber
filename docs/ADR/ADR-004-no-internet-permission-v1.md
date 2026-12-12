# ADR-004: v1 Ships Without the INTERNET Permission

**Status:** Accepted · **Date:** 2026-07 · **Deciders:** Project founder

## Context

DarkChamber's Phases 0–2 (vault, private camera, viewers, notes, metadata scrubber, shredder) have no network
features. A typical app template requests `android.permission.INTERNET` by default, and most dependencies assume it.
DarkChamber's central promise is that user files are never exfiltrated — a claim competitors make in privacy
policies that users cannot verify.

## Decision

Version 1.x releases declare **no `INTERNET` permission** on Android and make the equivalent claim verifiable on iOS
(no networking frameworks linked; noted in the privacy manifest / nutrition label). The release pipeline
**enforces** this: the release job asserts via `apkanalyzer` that the built APK's manifest has no `INTERNET`
permission and no permission outside a committed allowlist, and aborts otherwise (`docs/engineering/RELEASE.md` §5).

## Rationale

1. **It turns a promise into a verifiable fact.** Anyone can inspect the manifest and confirm the app is
   *physically incapable* of sending files anywhere. No closed-source competitor or privacy policy can match this.
2. **It's free.** Nothing in Phases 0–2 needs a network. There is no `core:network` module to depend on by accident
   (`docs/engineering/MODULES.md` §1).
3. **It hardens the supply chain.** Even a compromised dependency cannot exfiltrate data from a process with no
   network access.
4. **It sharpens engineering discipline.** Crash reporting, analytics and "phone home" features are structurally
   impossible, so the no-trackers commitment cannot erode one convenient SDK at a time.

## Consequences

- Crash/diagnostic triage relies on opt-in, user-readable local logs that users attach to GitHub issues themselves
  (`docs/engineering/PATTERNS.md` §4) and on store-console basic statistics.
- In-app update checks, remote config and news feeds are impossible in v1 — accepted; stores and F-Droid handle
  updates.
- **Opening a web link is not networking by this app, but it is a way out.** A reader can open an `http`/`https`
  link found in a vault file; after a dialog showing the full address, the app hands that one address to the browser
  — another app, with its own network access — and locks the vault behind it. The permission audit still holds (the
  app sends nothing itself), but "physically incapable of sending files anywhere" is a claim about the app's own
  process, not about an address the reader chose to open. What leaves, and what the site can learn: out-of-scope
  item 14 in `THREAT_MODEL.md`. The same holds for a file the user exports or shares to another app (items 16
  and 17).
- **Phase 3 (cloud backup) necessarily adds the permission** in the builds that ship sync. This is a *documented,
  ADR-recorded moment*: the permission arrives with the feature, the `core:network` module and updated store
  data-safety declarations, and marketing copy changes from "no network access" to "network used only for your own
  cloud backup." A dedicated ADR then records the design (OAuth on-device, ciphertext-only egress).
- The permissions allowlist (`config/permissions-allowlist.txt`) is version-controlled; any change to it shows in
  the diff and requires the security-review label.
