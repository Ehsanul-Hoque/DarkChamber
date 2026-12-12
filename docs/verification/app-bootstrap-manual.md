# Manual verification — app cold-open bootstrap

> Scope: the app host and composition root — the cold open, where each platform puts the vault, the catalog
> and storage wiring, and the iOS `Shared` framework. Run at release, and whenever the bootstrap, the vault-root
> resolution, the DI graph or the iOS framework export changes. The create / unlock / biometric flow is in
> [`session-gate-manual.md`](./session-gate-manual.md); setup and sign-off are in [`README.md`](./README.md).

## What is already automated (run these first)

- **`./gradlew :app:testAndroidHostTest :app:iosSimulatorArm64Test`** — the Koin graph resolves;
  `VaultBootstrapTest` creates a vault and reopens it (temp root, in-memory driver, `FakeSecureKeyStore`),
  plus the wrong-passphrase and biometric paths. On the simulator, `IosVaultRootResolverTest` resolves the
  real `<Documents>/vault`, checks it is excluded from backup, and creates and unlocks through the real graph.
- **`./gradlew :androidApp:connectedFossDebugAndroidTest`** (emulator or spare device — see the warning in
  [`README.md`](./README.md)) — boots the real graph with a real `Context`; checks that
  `<filesDir>/vault/db/catalog.db` and `keys/mk.wrapped` exist, that a `.dchm` object is written, and that
  **nothing lands in external or shared storage**. CI runs no instrumented tests.

## iOS — the `Shared` framework in Xcode

The Gradle tests run the iOS bootstrap code, but not the Swift-to-framework boundary the app uses.

### Build the app against the framework

1. Open `iosApp/iosApp.xcodeproj`. Pick the `iosApp` scheme and a simulator, and build (⌘B).
   - The **Compile Kotlin Framework** build phase runs `./gradlew :app:embedAndSignAppleFrameworkForXcode`,
     which builds and embeds `Shared.framework`.
   - `import Shared` resolves with no further wiring.
2. Run (⌘R). The app launches to the **Create** or **Unlock** screen.

### Build settings the static framework needs (already applied)

- **App (`Config.xcconfig`):** `OTHER_LDFLAGS` includes `-framework Shared -lsqlite3`. Without `-lsqlite3`
  the app link fails with about 31 undefined `_sqlite3_*` symbols. Gradle's own `-lsqlite3` covers only
  Gradle-built binaries.
- **`iosAppTests` target:** Framework Search Paths =
  `$(SRCROOT)/../app/build/xcode-frameworks/$(CONFIGURATION)/$(SDK_NAME)`. The test target does not inherit
  the app's `Config.xcconfig`.

### Run the XCTest

⌘U in Xcode, or:

```bash
xcodebuild test -project iosApp/iosApp.xcodeproj -scheme iosApp \
  -destination 'platform=iOS Simulator,name=iPhone 17'
```

Both cases in `iosApp/iosAppTests/DarkChamberVaultTests.swift` must pass:

- [ ] `testMainViewControllerBuildsThroughTheFramework` — the Compose gate builds through the framework
      (Koin graph and Decompose root).
- [ ] `testVaultRootIsExcludedFromBackup` — `<Documents>/vault` has `isExcludedFromBackup == true`.

## On a physical device

Real sandboxes, keystores and backup only show on a shipped device. Create a vault through the UI first.

### Android

- [ ] **Create.** Fresh install, create a vault. Logcat (tag `DarkChamber`) shows identifiers and codes only,
      never content.
- [ ] **Reopen.** Force-stop and relaunch. It opens on **Unlock** and unlocks the existing vault — not a new one.
- [ ] **App-private.** `adb shell run-as dev.ehsanfahad.darkchamber ls -R files/vault` lists `db/catalog.db`,
      `keys/mk.wrapped` and `objects/…/<id>.dchm`. Nothing of the vault is under `/sdcard`, external files or
      MediaStore.
- [ ] **Nothing in external storage.** `adb shell ls -R /sdcard/Android/data/dev.ehsanfahad.darkchamber`
      shows no `.dchm` and no plaintext.
- [ ] **No backup.** The manifest sets `allowBackup="false"` and deny-all backup and extraction rules.
      Optional: `adb backup` produces no app data.

### iOS

- [ ] **Create.** Build and run on a device; create a vault.
- [ ] **Reopen.** Swipe-kill and relaunch. It opens on **Unlock** and reopens the existing vault.
- [ ] **Out of backups.** The vault root keeps `isExcludedFromBackup == true` on the device. If you inspect a
      device backup, it holds no `Documents/vault`.
- [ ] **Nothing outside the vault.** No vault content appears in a shared container, the Files app or Photos.

## Sign-off

As in [`README.md`](./README.md), on **both** a physical Android device and a physical iPhone. Every check here
is release-blocking.
