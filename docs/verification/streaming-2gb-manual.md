# Manual verification — 2 GB streaming encrypt and decrypt (bounded RAM)

> Scope: the Phase 0 exit criterion — *encrypt and decrypt a 2 GB video by streaming, on both platforms, with
> plaintext never written to disk.* Checks that `:core:vault`'s `importObject` / `openObject` move an object far
> larger than RAM in memory bounded by the chunk size. Run at release, and whenever `core:vault`, `DchmCodec` or
> the streaming paths in storage or the session change. Setup and sign-off: [`README.md`](./README.md).

## What is already automated (run these first)

- **`./gradlew :core:vault:testAndroidHostTest :core:vault:iosSimulatorArm64Test`** — import → row →
  decrypt round-trips across chunk boundaries (empty, partial last chunk, many chunks), `openMeta` without the
  object, tamper → `IntegrityFailure`, `shredObject`, the clean-up when a row write fails (`VaultObjectsTest`),
  and the streaming round-trip at the default 16 MiB (`VaultStreamingTest`).

These prove every chunk boundary. This manual adds the 2 GiB scale and a look at memory.

## The 2 GiB run (same code path, more bytes)

`VaultStreamingTest` streams `streamTestBytes()` bytes from a generating source, through import and open, into
a hashing sink that keeps nothing, and checks the byte count and SHA-256. The plaintext is never held whole.

- **JVM host:**
  `./gradlew :core:vault:testAndroidHostTest -Pdchm.stream.bytes=2147483648 --rerun-tasks`
  - `--rerun-tasks` forces a real run past the up-to-date check.
  - This runs on your machine's JVM, not on a phone, so Android Studio's device Profiler does not apply.
    Watch memory with VisualVM or `jconsole` attached to the Gradle test worker, or read GC logs:
    `JAVA_TOOL_OPTIONS="-verbose:gc"` before the same command (an environment variable, not a Gradle flag).
  - Needs about 2 GiB free under the system temp directory.
- **iOS simulator:** `DCHM_STREAM_BYTES=2147483648 ./gradlew :core:vault:iosSimulatorArm64Test`
  - For a memory graph, run the test target from Xcode with `DCHM_STREAM_BYTES` set in the scheme and attach
    Instruments → Allocations.

### Pass criteria

- [ ] The test passes at 2 GiB on the JVM host.
- [ ] The test passes at 2 GiB on the iOS simulator.
- [ ] **Memory stays flat** for the whole run: a few MiB of live buffers, not the object's size. No climb
      toward 2 GiB, no out-of-memory.
- [ ] Time grows about linearly with size — one streaming pass, not a whole-file buffer.

## Plaintext never on disk

During and after a run:

- [ ] The only large file written is the **encrypted** container `<vaultRoot>/objects/ab/cd/<file_id>.dchm`.
      It starts with the `DCHM` prelude, then GCM chunks — never plaintext.
- [ ] Nothing in `tmp/` outlives the run, and nothing lands outside the app-private vault root (no MediaStore,
      shared cache or Photos entry).
- [ ] `openObject` writes only to the caller's sink — the decrypt path writes **no** plaintext file.

## End to end on a physical device

- [ ] Import a real ~2 GB video through the app, force-quit, relaunch, unlock with biometrics, and play it.
      Memory stays flat, playback starts without decrypting the whole file, and no plaintext copy appears in
      shared storage, Files or Photos.

To watch memory: Android Studio's Profiler, **Track Memory Consumption (Java/Kotlin Allocations)**, started with
the app launch ("Process start"); watch the live graph, not a single heap dump. iOS: Instruments → Allocations.
Kill → relaunch → biometric unlock on its own is in [`session-gate-manual.md`](./session-gate-manual.md).
