# CI/CD, Versioning & Releases

> Part of the [Engineering Guide](./README.md). Workflows, tag-based versioning, scripts, secrets, supply chain.

## 1. Workflows overview

| Workflow         | Trigger                    | Purpose                                                                     | State            |
|------------------|----------------------------|-----------------------------------------------------------------------------|------------------|
| `pr.yml`         | every PR to `main`         | quality gates (§2)                                                          | live             |
| `release.yml`    | manual `workflow_dispatch` | version from commits since the last tag → signed APK → tag + GitHub Release | `*.yml.disabled` |
| `test-build.yml` | manual, any branch         | throwaway-versioned APK as a GitHub **pre-release** (§8)                    | `*.yml.disabled` |
| `nightly.yml`    | schedule                   | checks too slow for every PR                                                | `*.yml.disabled` |

A disabled workflow is a template: don't mark it required in branch protection before it is enabled and green.

## 2. PR validation — `pr.yml`

The workflow file is the source of truth; its comments give the reasons. Jobs:

| Job                 | Runs                                                                                             |
|---------------------|--------------------------------------------------------------------------------------------------|
| `changes`           | the path filter (`dorny/paths-filter`) that decides whether `ios-tests` runs                     |
| `commit-messages`   | the commit checker's fixtures and the check over the PR; the pre-commit check's fixtures         |
| `dependency-review` | the supply-chain gate on new dependencies (public repositories only)                             |
| `build`             | `:konsist:test` first, then `assembleFossDebug` and the host suite                               |
| `quality`           | workflow files validated, then `spotlessCheck detekt`, then `koverVerify` (reports kept)         |
| `ios-tests`         | the iOS simulator suite and the device-architecture compile — non-draft PRs touching shared code |

`migrationTest` joins as a step once a release has shipped a fixture vault ([`TESTING.md`](./TESTING.md) §3.2).

## 3. Versioning — tag-based SemVer

- **SemVer** `MAJOR.MINOR.PATCH`; major and minor ≤ 99, patch ≤ 999.
- `versionCode = major*100000 + minor*1000 + patch` (monotonic, Play-safe).
- **The version comes from git tags**; nothing in the repo stores it. Read it with `git describe --tags --abbrev=0`;
  the Releases page is the record.
- The build resolves it in this order: CI's `-PversionName` / `-PversionCode` → the nearest tag → `0.0.0`. Check
  with `./gradlew :androidApp:printVersion`.
- Pre-1.0: a breaking change bumps **minor**.
- Everything since the last tag is **one** bump; the highest level wins (five `feat:`s → one minor).

[`scripts/compute-version.sh`](../../scripts/compute-version.sh) computes it and writes grouped release notes
(`build/release-notes.md`) and a Play "what's new" draft (`build/whatsnew-en-US.txt`).

## 4. Release — `release.yml`

Manual `workflow_dispatch`. Inputs: `level` (`auto` | `patch` | `minor` | `major`), `dry_run` (preview version and
changelog, change nothing), `threat_model_reviewed` (§5).

```
merge PRs freely → main accumulates commits (no releases)
        │  (you click "Run workflow")
        ▼
compute-version.sh ── level=none → stop (nothing release-worthy)
        ▼
[release checklist — §5]
        ▼
build-release-apk.sh   (signed; VERSION_NAME/CODE injected as Gradle props; FLAVOR=foss default)
        ▼
tag-and-release.sh     (annotated tag vX.Y.Z on main's HEAD + GitHub Release
                        with changelog body, APK + whatsnew as assets)
```

- Scripts: [`build-release-apk.sh`](../../scripts/build-release-apk.sh) (APK named
  `darkchamber-<flavor>-<version>.apk`) · [`tag-and-release.sh`](../../scripts/tag-and-release.sh).
- No commit is pushed to `main`.
- Store submission (Play, App Store) is manual; F-Droid builds from tags with its own recipe once listed.

## 5. Release checklist — automated where possible

Any failing step aborts the release, before tagging:

1. The full test suite, including the **format vectors**, and the **migration gate** once it exists ("old vaults
   always open").
2. **Permission audit** with `apkanalyzer` on the built APK: **hard-fail on `INTERNET`** (ADR-004), and fail on
   any permission not in `config/permissions-allowlist.txt`.
3. Dependency verification (§6) — implicit: once the metadata is committed, every Gradle call fails on an
   unverified artifact.
4. **A human confirmation** (`threat_model_reviewed: true`) that the release adds no undocumented threat-model
   change. The one step that stays manual on purpose.

## 6. Supply chain

- **Gradle dependency verification** (`gradle/verification-metadata.xml`, checksums and PGP where published).
  **Not committed yet**; once it is, an unpinned or altered artifact fails the build.
- **`actions/dependency-review-action`** flags new dependencies and licenses on PRs (public repositories only).
  New runtime dependencies are justified in the PR description, GPLv3 compatibility included.
- Dependency updates land only through reviewed PRs, never silently.
- **Pin by SHA any action with secret access.** The disabled release and test-build templates still use version
  tags; pin them before enabling.

## 7. Reproducible builds (v1.x goal → F-Droid)

- Pinned JDK and toolchains; deterministic output (fixed timestamps, stable resource order); no build-time network
  beyond verified dependency resolution. R8 is off for now; when enabled it must stay deterministic.
- Goal: F-Droid's build matches our APK bit for bit (minus signature).
- Verification steps (`apksigner verify --print-certs`, expected cert digest) go in the README once the first store
  build ships. A binary/source mismatch is a critical incident ([`SECURITY.md`](../../SECURITY.md)).

## 8. Test builds for testers — `test-build.yml`

[`scripts/publish-test-build.sh`](../../scripts/publish-test-build.sh) builds a signed APK from any branch with a
throwaway version (`0.0.0-<branch>-<shortsha>`, versionCode 1) and publishes a GitHub **pre-release** titled
`Test build: <branch>@<sha>`.

- Testers install from the Releases page: no accounts, no Play Services, no third-party distribution.
- Pre-releases are pruned from time to time; they are not supported versions ([`SECURITY.md`](../../SECURITY.md)).

## 9. Secrets & config

- **CI secrets:** `ANDROID_KEYSTORE_B64` (the keystore, base64), `ANDROID_KEYSTORE_PASS`, `ANDROID_KEY_PASS`, plus
  the `ANDROID_KEY_ALIAS` variable. That is the whole list: no service accounts or API keys, because there are no
  services.
- **CI signing:** `build-release-apk.sh` decodes the keystore to a temp dir, deletes it on exit (`trap`), and
  signs through `-Pandroid.injected.signing.*`. The keystore never touches the workspace.
- **Local signing** is conditional on `local.properties` (absent on CI): debug uses an optional shared dev keystore;
  a local release uses the prod keystore if present, else dev. No keys in the repo.
- **Flavors:** `foss` (F-Droid, GitHub; the release default) and `store` (Play). Identical in v1; Phase 3 adds Play
  Billing to `store` only. Build config, never secrets: the app holds none.
- `local.properties` is git-ignored; **no ignore rule covers keystore files**, so keep them outside the repo.
  Back up the release keystore offline (losing it loses the Play listing identity).
