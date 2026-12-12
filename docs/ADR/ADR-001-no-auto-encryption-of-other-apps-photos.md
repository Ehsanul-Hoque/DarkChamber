# ADR-001: No Auto-Encryption of Photos Taken by Other Apps

**Status:** Accepted · **Date:** 2026-07 · **Deciders:** Project founder

## Context

The original vision included a background service that would detect photos/videos created by *other* apps (e.g.,
the stock camera writing to `DCIM/Camera`) and encrypt them at once — before services like Google Photos could back
them up unencrypted.

## Decision

We will **not** build this. The private in-app camera, writing straight to encrypted app-private storage, is our
answer to the same need.

## Rationale

1. **Android permissions make it non-viable.** Under scoped storage (Android 11+), changing or deleting another
   app's media needs a system confirmation per operation (`MediaStore.createWriteRequest`/`createDeleteRequest`).
   The only bypass is `MANAGE_EXTERNAL_STORAGE` (All Files Access), which Google Play restricts to file managers,
   backup and anti-virus apps; a photo-encryption app requesting it risks rejection or removal.
2. **Timely detection is unreliable.** WorkManager's minimum periodic interval is 15 minutes, deferred by Doze.
   Near-instant reaction needs a persistent foreground service with a `FileObserver`, which OEM battery managers
   (Samsung, Xiaomi, etc.) routinely kill — so captures get silently missed.
3. **We'd be racing a system uploader.** Google Photos backup runs via Play Services and can upload new photos
   within seconds on Wi-Fi. No service can guarantee it wins, and a feature that "usually" protects photos is worse
   than one that honestly doesn't exist.
4. **Impossible on iOS.** Third-party apps cannot silently modify or delete Photos-library assets; `PHPhotoLibrary`
   deletion needs user confirmation and there is no background hook. An Android version would be a fragile,
   platform-exclusive feature.
5. **The reliable design meets the actual goal.** Photos from DarkChamber's own camera go straight into encrypted
   app-private storage, which shared-storage scanners (Google Photos backup included) never see. Plaintext never
   exists in shared storage — a stronger guarantee than post-hoc encryption could give.

## Consequences

- The in-app camera is a core, non-negotiable feature, not a convenience.
- For stock-camera photos, our guidance is honest: exclude folders from Google Photos backup, or use OS containers
  (Android 15 Private Space, Samsung Secure Folder, Google Photos Locked Folder), then import into DarkChamber.
- Revisit only if Google grants a written `MANAGE_EXTERNAL_STORAGE` exception — and even then Android-only, opt-in,
  and explicitly labeled best-effort.
