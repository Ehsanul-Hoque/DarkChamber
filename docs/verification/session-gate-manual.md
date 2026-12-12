# Manual verification — session gate, biometric unlock and lock lifecycle

> Scope: the session gate, the per-use biometric binding, the passphrase fallback, biometric invalidation,
> and locking (by hand and on leaving the app) — the parts that need a real Keystore or Keychain and a real
> Face / Touch ID or fingerprint prompt. Run at release, and whenever the `SecureKeyStore` or
> `BiometricAuthenticator` actuals, the gate or the lock lifecycle change. Setup and sign-off:
> [`README.md`](./README.md).

## What is already automated (run these first)

- **`./gradlew :app:testAndroidHostTest :app:iosSimulatorArm64Test`** — the gate's transitions
  (`RootComponentTest`); create → recovery key → enable biometrics → unlock, and biometric approve, deny and
  invalidated → forced passphrase (`LockedComponentTest`); the lock teardown on a manual lock and on `onStop`
  (`UnlockedComponentTest`); on the simulator, create and unlock by passphrase through the real graph.
- **`./gradlew :core:crypto:testAndroidHostTest :core:crypto:iosSimulatorArm64Test`** — `VaultSessionTest`
  through `FakeBiometricAuthenticator`: enroll → unlock, deny → error, invalidated → `IntegrityFailure`, and
  the passphrase still unlocks once the hardware slot is dead.

The two platform actuals are compile-checked only; the device checks below cover them.

## Before you start

Enroll a fingerprint or face on the device. To reach **Create** again, delete the app ([`README.md`](./README.md)).

## Checklist (on both a physical Android phone and a physical iPhone)

A failure in D or E is release-blocking.

### A. First-run create + recovery key

- [ ] A fresh install opens on **Create your vault**, not Unlock.
- [ ] The create copy says the passphrase can't be reset, and promises nothing more.
- [ ] Setting a passphrase shows the **recovery key**, grouped, in a monospace face.
- [ ] The recovery-key copy says plainly that losing it means losing the data, and that we never see it.
      Nothing beyond [`THREAT_MODEL.md`](../THREAT_MODEL.md).
- [ ] **I've saved it** moves on. There is no way past the key without it.

### A2. The gate stays responsive while it works

Key derivation (Argon2id, 64 MiB) is the one slow step. Run on the UI thread, it freezes the progress
indicator too — so a frozen spinner is the symptom.

- [ ] **Create vault** shows a progress indicator, and it **keeps spinning**.
- [ ] The same for **Unlock** with a passphrase.
- [ ] The screen stays interactive while deriving: the field still scrolls, the keyboard still dismisses.
- [ ] The recovery-key step shows **no** progress indicator.
- [ ] The **Unlock with biometrics?** step shows one **only** while the system prompt is being set up.
- [ ] The aperture **animates** between steps (closed → part-open) rather than jumping
      ([`DESIGN.md`](../DESIGN.md) §7.3).

### A3. Copying the recovery key

Both platforms do something with a copy by default that the app suppresses. A working copy proves nothing;
these checks prove the suppression.

- [ ] **Copy** puts the key on the clipboard. Pasted into a notes app, it matches character for character.
- [ ] The confirmation says it clears in about a minute, and promises nothing more — no claim the clipboard is
      private or secure.
- [ ] **Android 13+:** no preview toast shows the key, and the key is not in the keyboard's clipboard history.
- [ ] **Wait 60 seconds, then paste again.** The key is gone.
- [ ] **iOS, with a second Apple device on the same account:** copy, then within two minutes paste on the
      paired Mac or iPad. **Nothing appears** — Universal Clipboard must not carry the key.
- [ ] The "write it down" guidance is still there. Copying adds to it; it does not replace it.

### B. Enable biometrics (the per-use binding)

- [ ] The **Unlock with biometrics?** step appears, and says the passphrase still works. (On a device that
      cannot use biometrics it is skipped and the vault opens.)
- [ ] **Enable biometrics** shows a **real system prompt** (this is the enrollment wrap).
- [ ] Approving opens the vault's gallery.
- [ ] **Not now** also opens the gallery. Biometrics stay optional.

### C. Returning-user biometric unlock

- [ ] Kill the app and reopen it. It opens on **Unlock**, with **Unlock with biometrics** as the main action.
- [ ] Tap it: a real prompt; approving opens the vault.
- [ ] **Cancel** the prompt: the passphrase still unlocks. A wrong passphrase shows "That passphrase didn't
      work. Try again." — not a crash.

### D. Biometric invalidation → forced passphrase

- [ ] With the app closed, **enroll a new fingerprint or re-enroll Face ID** in the device settings.
- [ ] Reopen and try biometric unlock. It fails, the biometric action is gone, and the screen says biometrics
      changed and asks for the passphrase.
- [ ] The passphrase unlocks (the passphrase and recovery slots are untouched).
- [ ] Turn biometrics back on: a fresh prompt, and the next relaunch unlocks by biometrics again. The app has
      no settings screen yet, so this check waits for one; until then, record it as not run.

### E. Lock lifecycle

- [ ] Unlocked, tap **Lock**: back to the Unlock screen.
- [ ] Unlock, go Home, reopen: **Locked**. The session did not survive the background.
- [ ] Android: **rotate** while unlocked. It stays unlocked — only a real background locks.
- [ ] Android: tap **Add files**; the picker opens and the app stops. Pick a file: you return to the
      **gallery**, still unlocked, and the file imports. A picker the app opened is the one background that does
      not lock ([`THREAT_MODEL.md`](../THREAT_MODEL.md)).
- [ ] Android: tap **Add files**, leave the picker open and **walk away for 3 minutes**. The vault is
      **Locked** when you come back — the deferral ends.
- [ ] After a lock, `tmp/` is empty. Lock with a picture open, then
      `adb shell run-as dev.ehsanfahad.darkchamber ls files/vault/tmp` prints nothing.

### F. Honesty + confinement (spot check)

- [ ] No screen promises more than [`THREAT_MODEL.md`](../THREAT_MODEL.md): no "military-grade", no
      "permanently erased", no "we can recover it".
- [ ] Android: `aapt2 dump badging` on the release APK lists **no INTERNET** and only the permissions in
      `config/permissions-allowlist.txt`.

## Sign-off

As in [`README.md`](./README.md). A failure in D or E is release-blocking (a security invariant); a failure in
A–C or F is a UX or correctness bug to fix before release.
