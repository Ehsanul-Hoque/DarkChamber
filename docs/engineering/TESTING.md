# Testing & Code Quality

> Part of the [Engineering Guide](./README.md). Tests are written before implementation; coverage and architecture
> rules gate CI.

## 1. Tooling

| Tool                        | Used for                                                                  |
|-----------------------------|---------------------------------------------------------------------------|
| `kotlin-test`               | assertions, common test entry points                                      |
| `kotlinx-coroutines-test`   | `runTest`, virtual time, test dispatchers                                 |
| **Turbine**                 | asserting `Flow` emission sequences                                       |
| in-memory SQLDelight driver | catalog and vault tests without a device                                  |
| Compose `ui-test`           | Compose UI tests, written once in `commonTest` (§8)                       |
| **Robolectric**             | the Android framework on the JVM, so UI tests run on the host (§8)        |
| **Konsist**                 | architecture, security and copy rules ([`MODULES.md`](./MODULES.md) §4.2) |

## 2. What to test at each layer

- **`core:crypto`** — see §3. Pure tests, no mocks of the crypto itself.
- **domain** — use cases with fake repositories.
- **data** — against in-memory SQLDelight and a temp-dir `core:storage`; assert the mapping, and that plaintext
  never lands outside the sandbox.
- **presentation** — components: drive intents, assert exact state sequences ([`PATTERNS.md`](./PATTERNS.md) §3),
  including a lock mid-operation (a dead session surfaces a typed error, never a crash or stale decrypted state).
- **screens** — a decision belongs in a tested function; what only the drawn screen shows (which message, which
  button is enabled, which callback a tap reaches) is a Compose UI test (§8).

## 3. Security-critical gates (the RLS-equivalent)

The format and migrations can silently destroy user trust. Both are release-blocking.

### 3.1 Format test vectors ([`FORMAT.md`](../FORMAT.md) §7)

- `docs/format-test-vectors/` holds, per cipher_id, fixed keys, nonces and plaintexts with expected ciphertext
  (single-chunk, multi-chunk, empty), **plus negative vectors that MUST fail**: bad tag, reordered chunks,
  truncated stream, wrong `is_last_flag`, altered prelude.
- `core:crypto`'s host tests load and run them on every PR.
- **Completeness is a test:** every supported format version and cipher_id (one constant in `core:crypto`) must
  have a vector set, so a cipher added without vectors fails the suite.

### 3.2 Migration gate

**Not yet built** (`migrationTest` arrives after v1.0). The rule it will enforce:

- fixture vaults, tiny and committed per release, from **every previously released schema and format version**,
  are opened by the current build; every item decrypts and every catalog row survives;
- a failed migration fails *closed* in production code (refuse to run, vault untouched);
- "Old vaults always open" ([`../ARCHITECTURE.md`](../ARCHITECTURE.md) §14).

### 3.3 Fixtures for other people's formats come from other people's tools

A parser tested only on bytes its author typed proves only the author's reading of the format.

- Every file the scrubber is tested on is made by a tool that is not ours (`exiftool`, `ffmpeg`, `sips`),
  committed under `core/scrub/src/commonTest/fixtures/` with the exact command in that folder's `README.md`.
- The build turns them into Kotlin sources, so the host and the simulator test the same bytes.
- Expected results come from the same tools reading our output (`exiftool` listings, `-validate`) and from the
  platforms' decoders.
- A variant a tool cannot make is the smallest valid change to a tool-made file (a box renamed to `free` at the
  same size, not removed, so absolute offsets do not shift).
- A negative case must break what a reader has to read, or it proves nothing.
- A lookup table (tag → category) gets one fixture per entry.

### 3.4 Property/round-trip fuzzing (planned — not in the tree yet)

Planned: random round-trips (encrypt → decrypt == identity, sizes 0..multi-chunk; random truncations and bit
flips must fail authentication), bounded per PR, larger nightly. Until then the codec's tests and the vectors
(§3.1) cover these cases with fixed inputs.

## 4. Coverage policy — Kover

**Enforced: measured floors.** Kover runs per module (never merged) over the JVM host tests. Each module is gated
at the **line coverage measured for it**, rounded down. A floor only rises: when coverage does, raise the number
in the `darkchamber.quality` plugin's map and in this table. A measured module with no floor fails the build.

| Module               | Floor (line %) |
|----------------------|----------------|
| `:core:scrub`        | 99             |
| `:core:vault`        | 96             |
| `:core:storage`      | 94             |
| `:core:crypto`       | 88             |
| `:core:db`           | 88             |
| `:core:designsystem` | 83             |
| `:feature:vault`     | 70             |
| `:core:model`        | 65             |
| `:feature:camera`    | 61             |
| `:core:logging`      | 56             |
| `:app`               | 52             |

- Not measured: `:core:testing`, `:konsist`, `:androidApp`. `iosMain` code is never compiled for the JVM; the
  iOS suite runs it, unmeasured.
- Excluded: generated code (SQLDelight's classes, in `:core:db`'s build file; Compose resource accessors, in the
  `darkchamber.compose.resources` plugin).

**Targets — where the floors are headed, not gates.** A floor set to a target, not a measurement, would lie.

| Scope                 | Target                                                      |
|-----------------------|-------------------------------------------------------------|
| `core:crypto`         | **95** (then 100; every uncovered line justified in the PR) |
| domain (all features) | 90                                                          |
| data / presentation   | 80                                                          |
| overall               | 80                                                          |

CI keeps each module's Kover report as the `quality` job's `kover-reports` artifact, also when a gate fails.

## 5. Quality tools

Applied by the `darkchamber.quality` plugin ([`MODULES.md`](./MODULES.md) §5); configs at the repo root.

| Tool                      | Config                     | Enforces                             | Task                              |
|---------------------------|----------------------------|--------------------------------------|-----------------------------------|
| **Spotless** (ktlint 1.8) | `.editorconfig`            | formatting, ktlint and Compose rules | `spotlessCheck` / `spotlessApply` |
| **detekt** (2.0 alpha)    | `config/detekt/detekt.yml` | static analysis, complexity          | `detekt`                          |
| **Konsist**               | `:konsist` module          | architecture, security, copy rules   | `:konsist:test`                   |
| **Kover**                 | quality plugin             | per-module coverage floors (§4)      | `koverVerify`                     |

- **ktlint runs through Spotless** (the ktlint Gradle plugin breaks the configuration cache). The plugin passes
  the Compose rules' `compose_*` settings on from `.editorconfig`, their one home.
- **Suppress at the site, with the reason beside it**, when a file cannot follow a rule.
- **detekt is a pinned 2.0 pre-release** (1.23 cannot read this Kotlin's metadata). Only the plain `detekt` task
  runs; type resolution waits for 2.0 stable. `detekt.yml` holds only departures from the defaults, each with
  its reason.
- **Baselines:** one per module, **never in `core:crypto`**. An entry is a rule plus a declaration, so a new
  finding of the same rule in the same declaration also passes — review covers it.
- The Compose rules run once, in ktlint, not again in detekt.
- **Konsist is not in the quality plugin**: its rules run as `:konsist:test`; there is no `konsistTest`.
- **Workflow files are checked first** in the `quality` job: `check-jsonschema` against the GitHub Actions
  schema and `yamllint --strict` (`config/yamllint.yml`), over `pr.yml` and every `*.yml.disabled`.
- The whole-repo reformat commit is in `.git-blame-ignore-revs` ([`WORKFLOW.md`](./WORKFLOW.md) §1).

## 6. Running

```bash
./gradlew :konsist:test               # architecture + security invariants + copy in resources
./gradlew spotlessApply               # fix formatting — before committing
./gradlew spotlessCheck detekt        # formatting + static analysis, as CI runs them
./gradlew testAndroidHostTest         # fast JVM suite (incl. format vectors and the UI tests)
./gradlew iosSimulatorArm64Test       # iOS simulator suite
./gradlew koverVerify                 # per-module coverage floors
./gradlew koverHtmlReport             # per module: <module>/build/reports/kover/html
```

Run the iOS suite locally before any iOS-visible change. CI runs it only on non-draft PRs that touch shared code
([`RELEASE.md`](./RELEASE.md) §2), and it is the only suite that runs the native SQLite driver, the iOS seams and
the codec on a second platform (the committed vectors run on the host only).

## 7. What only a device can show

Some guarantees no unit test can express:

- a real picker returns what we think it does;
- a platform decoder produces a sensible image;
- a screenshot is actually blocked;
- **nothing in a window reaches the platform's autofill and content-capture structures** (the screenshot flag
  does not cover them);
- plaintext is absent from a real database file on real storage.

These are checklists in [`../verification/`](../verification), one per area. Each states **what must be true**,
not how one run checked it, with the release-blocking lines marked. Run them at release and whenever their area
changes.

## 8. Compose UI tests

**Written once, run on both platforms.** A UI test is a `commonTest` class extending `UiTest` (`:core:testing`)
and using Compose's `v2` `runComposeUiTest`. On the Android host it runs under Robolectric; on the iOS simulator,
natively. Only `UiTest` subclasses pay Robolectric's start-up.

**Opt a module in** with `id("darkchamber.compose.uitest")` beside its `darkchamber.kmp.*` plugin
([`MODULES.md`](./MODULES.md) §5).

**Helpers** (`:core:testing`):

- `setThemedContent { }` — draws inside `DarkChamberTheme`;
- `onButton(label)` — the button with exactly that label, enabled or not, never a title sharing its words;
- `hasRole(role)`;
- `assertNoText(text)` — no node shows the text, alone or in a sentence; for lines a state must **not** say
  (hard rule 6).

**Finding things:**

- **By what the user sees or hears, never a retyped word.** Expected text comes from the format function the
  screen calls, resolved in the test (`ViewerFormat.cancel().resolve()`).
- **Labels, not test tags.** The label is often the claim under test, and `onButton` checks what a screen reader
  announces. Use tags only where nothing perceivable identifies a node.
- An icon button by its content description; a text field by its label. A **disabled** field has no set-text
  action, so `hasSetTextAction()` cannot find it.

**Through the parent screen.** Drive the screen with a state and no-op callbacks, except those asserted
(`TestGalleryScreen`, `TestViewerScreen`), rather than widening a private composable. To walk a dialog through
states, hold its input in a `mutableStateOf` the test reassigns.

**Test the screen's decision, and prove the test can fail.** Decision functions have their own unit tests; a UI
test asserts the screen *uses* them. Mutation-check each UI test against the screen's wiring on both platforms
(a swapped callback, a guard forced true, the decision bypassed), with a control mutation that must survive.
Pixels, fonts, real touch and vendor quirks stay with the device checks (§7).

## 9. Copy tests

Copy is a resource returned as `Copy` by a format object ([`PATTERNS.md`](./PATTERNS.md) §6). Its tests keep the
words a user reads under test.

- **Assert the English a user reads, written out:**
  `assertEquals("2 files weren't added.", GalleryFormat.failedCount(2).resolve())`. The literal *is* the spec;
  reading it from the resource would let a resource edit pass with every test green.
- **An honesty rule is an absence over resolved text** (no cause named; never "empty" for a listing not read),
  looped over every branch: both plural forms, the exact-one and zero sentences, every per-case sentence.
- **Decision tests compare lines, not words.** A test that must not load resources compares `Copy` values
  (`assertEquals(AppFormat.albums(), crumbFor(…))`); the words stay pinned in the format object's own test.
- **Where they run:** a test that resolves extends **`ResourceTest`** (`UiTest` by another name). A module's
  own `strings.xml` is read on both platforms; `Copy`'s resolver tests read `:core:testing`'s fixture strings
  from `androidHostTest` only, since the simulator reads only the module's own resources.
- **Mutation-check against the resource file too:** swap a plural's `one` and `other`, drop an argument, return
  the exact-one sentence for many — each must fail, on host and simulator.
- **The Konsist copy rules** ([`MODULES.md`](./MODULES.md) §4.2) are checked by planting each spelling in
  production files (with controls that must pass) and by running them on a tree that still held copy in Kotlin.
