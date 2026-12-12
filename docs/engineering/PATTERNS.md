# Code Patterns

> Part of the [Engineering Guide](./README.md). DI, navigation & the session gate, presentation, logging, error
> handling, user-facing copy. Module boundaries are in [`MODULES.md`](./MODULES.md); runtime design in
> [`../ARCHITECTURE.md`](../ARCHITECTURE.md).

## 1. Dependency injection — Koin

- **The app module is the composition root**: `commonAppModule` plus an `expect fun platformModule()` per
  platform, started by the hosts (`startKoin` in `:androidApp`, `MainViewController` on iOS).
- No `core:di` aggregator — it would invert the isolation rule.
- **Session-scoped features expose a factory, not a module.** A feature that needs the vault's session scope
  (anything reaching `VaultObjects`) cannot own a Koin module without hardcoding the app's scope qualifier or
  resolving from the root graph, where a live session must never be registered.
    - The feature exports factory functions taking what they need (`vaultGalleryComponent(...)`,
      `cameraSession(...)`); the app calls them inside the session scope.
    - Both built features work this way. A feature with only root-scope dependencies may own a Koin module in
      its `di/` folder.

## 2. Navigation & the session gate — Decompose

Decompose owns the component tree, back stack and config serialization. A feature exposes component interfaces
and factories; the app maps configs to components.

**The session gate is structural.** The root has exactly two children:

```
RootComponent
├── LockedComponent      # create, unlock (passphrase, biometric), recovery
└── UnlockedComponent    # the whole feature tree — REQUIRES a live VaultSession
```

- `UnlockedComponent` is *constructed with* a non-null `VaultSession`.
- On lock, the root **replaces the whole Unlocked subtree with Locked**: every screen, viewer and decrypted cache
  goes by construction, not by per-screen cleanup.
- No feature screen can exist without a session, because its parent cannot. Lifecycle:
  [`../ARCHITECTURE.md`](../ARCHITECTURE.md) §8.
- Never add a decrypted-content screen outside the Unlocked subtree.

## 3. Presentation — the component *is* the state holder

No separate ViewModel layer. A Decompose component holds its state and exposes named intents; the composable
renders it and calls them. No `androidx.lifecycle` in feature modules.

```kotlin
interface VaultGalleryComponent {
    val state: Value<GalleryState>   // immutable UI state
    fun importPhotos()               // named intents, not onIntent(sealed Intent)
}

class DefaultVaultGalleryComponent(
    componentContext: ComponentContext,
    private val imports: VaultImports,
    mainContext: CoroutineContext = Dispatchers.Main,
) : VaultGalleryComponent, ComponentContext by componentContext {
    private val scope = CoroutineScope(mainContext + SupervisorJob())
    private val _state = MutableValue(GalleryState())
    override val state: Value<GalleryState> = _state
    init { doOnDestroy { scope.cancel() } }
}
```

Rules:

- **Inject `mainContext`** (default `Dispatchers.Main`), so host tests run without a main looper. Long or blocking
  work gets its own injected context.
- **Set guards synchronously**, before the coroutine is scheduled — a busy flag set inside `launch` lets a double
  tap through.
- **State holds ids and display metadata, never decrypted bytes.** Decrypted content lives in session-scoped
  caches, so a retained state cannot pin plaintext past a lock.
- **One-shot effects only where a screen needs one** — not an empty `Flow<Effect>` on every component.

Testing: assert on `Value` directly; use Turbine for a `Flow`. Under `UnconfinedTestDispatcher` a coroutine an
intent starts completes inline, which hides middle states and concurrency — use `StandardTestDispatcher` to
exercise a guard or see work while it runs.

### 3.1 Work that outlives a screen but not the session

Some work (an import of fifty files) must survive the user leaving the screen, but never a lock. It lives in an
object owned by the **session scope**, on the session's job; the component only watches it.

```kotlin
// In the unlocked subtree, which owns the session scope:
private val featureWork = SupervisorJob()          // cancelled FIRST on lock
private val imports = vaultImports(…, scope = CoroutineScope(mainContext + featureWork))

// The screen forwards intents; it does not own the work.
class DefaultVaultGalleryComponent(private val imports: VaultImports, …) {
    init { imports.state.onEach(::onImportState).launchIn(scope) }
    override fun importFiles() = imports.importFiles()
}
```

**Order on lock:** cancel the session's work, *then* zeroize the key, purge scratch, close the driver, dispose
the scope. Work inside a blocking call is stopped by the guarded source it reads. Lock never *waits* for work.

Rules:

- **The state is a `StateFlow` the screen observes**, so a rebuilt component picks it up. Keep it whole — don't
  copy it into component flags.
- **Guards belong to the work, not the screen.**
- **Nothing persists across a lock**, so if a lock can end the work, tell the user *before* it starts.
- **Destroying a screen must not cancel the work** — keep a test for it.

## 4. Logging — local, honest, minimal

**Kermit** in `core:logging`, local writers only:

1. **Platform writer** (Logcat / Xcode console), Info and above.
2. **Planned: an opt-in diagnostic file.** Off by default; app-private, readable and exportable by the user in
   the app, with a visible banner while on and auto-off after 24 h. The user attaches it to an issue *themselves*.

Rejected, so they are not re-proposed:

- **Crash or analytics SDKs** (Crashlytics etc.) — break the no-trackers promise and Play's "no data collected".
- **Logs only we can decrypt** — a file on the user's device that only we can read inverts the app's premise.

**Hard rule 4:** logs never contain file names, note titles or bodies, album names, key material, passphrases or
any plaintext from vault items. Ids, event names, sizes and error codes only. Log a `VaultError` through
`logVaultError`, which reduces it to a code. Domain `toString()` is redacted.

## 5. Error handling — typed results

Use cases and repositories return `Outcome<T>` (`Ok(value) | Err(VaultError)`, hand-rolled in `core:model`, no
Arrow). No exception crosses a layer. `VaultError` (see `VaultError.kt` for every case) groups `Crypto.*`
(`IntegrityFailure`, `UnsupportedFormatVersion`, `MalformedContainer`), `Auth.*`, `Storage.*`, `Stopped`, `Io`,
`Db` and `Unexpected` (the fail-closed catch-all at a boundary).

`data` maps platform and library exceptions to `VaultError`; `presentation` maps errors to states. Rules with
security or honesty weight:

- **`IntegrityFailure` is never silently retried or partially rendered.** Flag the item, tell the user plainly
  (possible tampering or corruption), log the id only.
- **`UnsupportedFormatVersion` produces the "update the app" path** ([`FORMAT.md`](../FORMAT.md) §6) — never a
  generic error or a crash. `MalformedContainer` is not that path.
- **Copy names a cause only from a `Storage.*` case**, never from an `Io` whose throwable hints at one.
- **`Stopped` is not a failure**: copy never names one, and nothing retries.
- A `cause` is carried only for the logging boundary to redact; never log it directly.

## 6. User-facing copy — resources and `Copy`

Copy lives in each UI module's `composeResources/values/strings.xml`; how to write a line is
[`DESIGN.md`](../DESIGN.md) §11.

**A format object decides and returns a `Copy`, not text.** One per screen area — `AppFormat` (plus
`NotSavedFormat.kt`, `SharedCopiesFormat`) in `:app`, `CameraFormat`, `GalleryFormat`, `ViewerFormat`. Plain,
fast, unit-tested functions: no composition, no suspension.

**`Copy`** (`core:designsystem`) names a line without resolving it:

| Variant                                                 | For                                                                            |
|---------------------------------------------------------|--------------------------------------------------------------------------------|
| `Copy.Text(resource, args)`                             | a sentence; its arguments are `Copy` too, so sentences nest                    |
| `Copy.Plural(resource, count, args)`                    | a sentence that prints a count                                                 |
| `Copy.Verbatim(text)`                                   | what the user wrote (a name), passed through untouched, never read as a format |
| `Copy.Number(value, minDigits)`, `Tenths`, `Hundredths` | a number, written by `Numbers`                                                 |

Variants have value equality, so a decision test compares lines without loading resources. `toString` names the
resource and an argument count, never words (hard rule 4 — resolved copy never goes into a log).

**Resolve at the edge:**

- in a composable, `copy.text()`;
- a `semantics { }` block or `CustomAccessibilityAction` is not a composition: resolve with `text()` before it;
- a builder outside composition (an `AnnotatedString` in `remember`) takes words resolved beforehand, as a
  parameter or a `remember` key;
- elsewhere, the suspending `copy.resolve()` (e.g. the biometric prompt's words, resolved in `:app`).

**Wiring.** Opt in with `darkchamber.compose.resources` ([`MODULES.md`](./MODULES.md) §5), which generates an
internal `Res` in `<module package>.resources`; import accessors by name. Keys describe the message
(`files_not_added`), not where it sits. A word several modules show ("Cancel") is repeated per module, keeping
features independent.

**Enforced** by Konsist ([`MODULES.md`](./MODULES.md) §4.2); tested as in [`TESTING.md`](./TESTING.md) §9.
