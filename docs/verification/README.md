# Manual verification — shared setup

Each manual in this folder covers one area. It states **what must be true**, lists the automated tests to
run first, then the device checks. This page holds what every manual shares.

## Build + install

- **Android:** `./gradlew :androidApp:installFossDebug` (device connected, USB debugging on).
- **iOS:** open `iosApp/iosApp.xcodeproj` in Xcode, pick a simulator or a device (and your team), Run (⌘R).
  The simulator has no camera.

Use a throwaway vault and a throwaway passphrase. Nothing here depends on particular files: each manual
says what kinds of file it needs.

To start again from the **Create** screen, delete the app (Android `adb uninstall dev.ehsanfahad.darkchamber`;
iOS delete it from the device, or `xcrun simctl uninstall`). There is no in-app reset yet.

Never run a Gradle `connected…AndroidTest` task on a phone holding a vault you care about: it uninstalls the
app, and the vault with it.

## Where the vault lives

- **Android:** `files/vault/` in app-private storage. Read it from a debuggable build with
  `adb shell run-as dev.ehsanfahad.darkchamber <command>`. Quote the whole remote command when it holds
  parentheses or a pipe.
- **iOS:** `<container>/Documents/vault`; read it with Xcode's device file browser.

Inside: `db/catalog.db`, `keys/`, `objects/` (`.dchm` files only), `thumbs/`, `tmp/` (emptied on lock) and
`shared/` (a share's copies).

## Reading the screen

Screenshot blocking is on for the whole app, so **screen captures come back blank** on Android. A view-hierarchy
dump (`adb shell uiautomator dump`) reads the tree, not the pixels. It gives the words on screen and exact
bounds, which is what layout checks need.

When you drive a device from a terminal:

- **Confirm which app is in front before every dump and every input.** A failed dump leaves the last one in
  place, so the next read shows a screen that is gone. Make a failed dump fail loudly. Typing blind is worse: a
  passphrase sent to the wrong window lands in whatever has focus, such as a launcher's search box.
- **Scroll a listing until it stops growing before you count it.** A fixed number of swipes under-counts a tall
  grid, and two under-counts that agree look like "nothing was lost". A stronger check: the whole-vault count
  equals the unfiled count plus each album's count.

## Sign-off

Record the device models and OS versions, the date, and the app version (`./gradlew :androidApp:printVersion`)
in the release checklist entry for the build. A failure in a section the manual marks release-blocking blocks
the release. Any other failure is a correctness or UX bug to fix before release.
