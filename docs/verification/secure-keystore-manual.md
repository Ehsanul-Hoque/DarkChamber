# Manual verification — SecureKeyStore (hardware slot)

> Scope: the two platform `SecureKeyStore` actuals (`AndroidSecureKeyStore`, `IosSecureKeyStore`), which CI
> cannot run. Run at release, and whenever either actual or its use of platform crypto changes. **A release is
> not signed off until this passes on real hardware.** Setup and sign-off: [`README.md`](./README.md).

## Why a device is needed

The slot's logic (add, unlock, remove, living beside the passphrase and recovery slots) is unit-tested with
`FakeSecureKeyStore` (`VaultSessionTest`, `FakeSecureKeyStoreTest`). The fake cannot stand in for the
platform's secure hardware: Android's non-exportable keystore key, StrongBox and device-unlocked gating; iOS's
Keychain access control. In CI the actuals are only compiled (`assembleFossDebug`;
`compileKotlinIosSimulatorArm64` and `iosArm64`).

## What the slot is, and is not

- **Is:** the MasterKey wrapped under a hardware-backed platform key that releases only after a biometric
  prompt for that one use (Android: `setUserAuthenticationRequired` + `BiometricPrompt.CryptoObject`; iOS:
  `kSecAccessControlBiometryCurrentSet` + `LAContext`), and only while the device is unlocked.
- **Is not:** an app lock ([ADR-002](../ADR/ADR-002-no-app-lock-feature.md)). It guards our own MasterKey
  wrap, not the app's UI.
- **Device-local:** never in a backup; useless on another device. The passphrase and recovery key are the
  cross-device ways in.

Drive these checks through the app ([`session-gate-manual.md`](./session-gate-manual.md) B–D) or a build
that calls `VaultSession` directly.

## Android — `AndroidSecureKeyStore`

Run on a physical device **with** StrongBox (for example a Pixel 3 or later), and once on one **without**.

- [ ] `isAvailable()` returns `true` (minSdk 24 to current).
- [ ] **Wrap:** `addHardwareSlot` prompts once and produces a `hardwareWrap`. The keystore alias
      `darkchamber.mk.hardware` now exists (created on the first wrap).
- [ ] **Unlock:** `unlockWithHardware` prompts and recovers the MasterKey. A DEK wrapped *before* the slot was
      added still opens — same MasterKey, nothing re-encrypted.
- [ ] **StrongBox present:** the key is StrongBox-backed (no `StrongBoxUnavailableException`) and round-trips.
- [ ] **StrongBox absent:** key generation falls back to the TEE-backed keystore and still round-trips.
- [ ] **Device-unlocked gating** (`setUnlockedDeviceRequired`, API 28+): unwrap **fails** while the device is
      locked and **succeeds** once unlocked. The failure is `IntegrityFailure`, never a crash.
- [ ] **Invalidation:** after enrolling a new biometric, unwrap maps `KeyPermanentlyInvalidatedException` to
      `IntegrityFailure` (no throw). Passphrase and recovery still unlock.
- [ ] **Delete:** `removeHardwareSlot` / `deleteHardwareKey` removes the alias. Unwrapping a stale blob then
      returns `IntegrityFailure`. A second delete does nothing.
- [ ] **Re-add:** after a delete, `addHardwareSlot` makes a new key and unlock works again.
- [ ] Passphrase and recovery slots work throughout.

## iOS — `IosSecureKeyStore`

Run on the simulator (with enrolled biometrics simulated) **and** at least once on a physical device.

- [ ] `isAvailable()` returns `true`.
- [ ] **Wrap:** `addHardwareSlot` stores the MasterKey as a Keychain generic-password item (service
      `dev.ehsanfahad.darkchamber.vault`, account `mk.hardware`, `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`,
      biometric access control). `wrap` returns a 1-byte marker blob.
- [ ] **Unlock:** `unlockWithHardware` recovers the MasterKey. A DEK wrapped before the slot existed still opens.
- [ ] **Delete:** `removeHardwareSlot` / `deleteHardwareKey` calls `SecItemDelete`. Unwrap then returns
      `IntegrityFailure`. A second delete does nothing (`errSecItemNotFound` tolerated).
- [ ] **Re-add:** after a delete, `addHardwareSlot` adds the item again and unlock works.
- [ ] **Overwrite:** calling `wrap` twice does not fail with `errSecDuplicateItem`.
- [ ] **Device locked (device only):** the item cannot be read while the device is locked, so unwrap returns
      `IntegrityFailure`; it succeeds once unlocked.
- [ ] Passphrase and recovery slots work throughout.

## Confinement (check at review; no device needed)

- [ ] `java.security.*` / `javax.crypto.*` appear only in `SecureKeyStore.android.kt`.
- [ ] `platform.Security` appears only in `SecureKeyStore.ios.kt`.
- [ ] `CryptographyKotlinEngine` still imports only `dev.whyoleg.cryptography.*`. No networking or analytics
      dependency; no `INTERNET` permission.
