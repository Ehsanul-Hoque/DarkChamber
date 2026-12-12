# ADR-003: No Sandboxing / Isolation of Other Apps

**Status:** Accepted · **Date:** 2026-07 · **Deciders:** Project founder

## Context

Privacy-hostile apps (Facebook, Instagram, etc.) appear to "remember" users across uninstall/reinstall and to track
activity in other apps. The idea was raised to build a sandbox inside (or alongside) DarkChamber that isolates such
apps so they can no longer track other apps or keep data across uninstalls.

## Decision

DarkChamber will **not** include any sandboxing/isolation of other apps. A separate Shelter-style isolation app is
deferred indefinitely (Phase 5 at the earliest, Android-only, and only with honest framing). The nearer-term suite
candidate for this need is a **privacy auditor/educator** app instead.

## Rationale

1. **The observed tracking is mostly not local, so a local sandbox can't stop it.** Login "memory" across
   reinstalls comes mainly from server-side device identification: the OS Advertising ID, device fingerprinting
   (model/screen/locale/network/DRM ID), IP address and identity graphs — not files hidden on the device.
   "Off-Facebook Activity" reflects **other** apps and websites embedding Meta's SDK/Pixel and reporting from their
   side; the Facebook app is not reading other apps' data locally (the OS sandbox already prevents that).
2. **What a sandbox *can* do, the OS increasingly does.** Android work profiles (behind Shelter/Island) give
   OS-enforced storage/contacts/account separation and app freezing. Android 15's **Private Space** ships much of
   this natively; on iOS, third-party isolation cannot be built at all.
3. **Honesty constraint.** Marketing isolation as "stops Facebook tracking" would be false — the dominant channels
   (Advertising ID, SDK-side reporting, fingerprinting, IP) survive it. We do not ship features whose implied promise
   exceeds their real effect.
4. **Cost/scope.** A device-policy-controller app is deep Android-internals work with a heavy support burden,
   shrinking value after Private Space, and no iOS story. It shares no meaningful code with DarkChamber's crypto
   core.

## Consequences

- DarkChamber's permission footprint and scope stay minimal; the vault does not become a "security suite."
- The need is met honestly through education and a possible future **privacy auditor** companion app: surface
  trackers embedded in installed apps (e.g., Exodus Privacy data), guide users to reset/delete the Advertising ID,
  disable Off-Facebook Activity, enable App Tracking Transparency (iOS), and set up Private Space/Shelter (Android).
- If a standalone isolation app is ever built (Phase 5+), it must be positioned as "freeze and separate" — never as
  "stop tracking."
