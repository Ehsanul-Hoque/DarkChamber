# Git Workflow

> Part of the [Engineering Guide](./README.md). Hooks, commit conventions, branching. Work is planned in
> **phases** ([`../../ROADMAP.md`](../../ROADMAP.md)).

## 1. Hooks

The hooks are plain shell in [`.githooks/`](../../.githooks); no hook manager. Point your clone at them once:

```bash
./gradlew installGitHooks      # sets: git config core.hooksPath .githooks
```

**`commit-msg`** runs CI's own check — [`scripts/check-commits.sh`](../../scripts/check-commits.sh)
`--message-file` — so the subject pattern and the scopes in
[`config/commit-scopes.txt`](../../config/commit-scopes.txt) (§2) match the PR check.

- Subjects git writes itself (merges, `fixup!` / `squash!` / `amend!`) pass the hook; squash a fixup before you
  push, because the PR check refuses it.
- A rule of your own: an executable `hooks/commit-msg.local` in your git directory (`.git/hooks/commit-msg.local`
  in a plain clone) runs after the shared check, with the same message file. Never committed.

**`pre-commit`** runs `./gradlew spotlessCheck detekt` (CI's `quality` checks, [`TESTING.md`](./TESTING.md) §5)
through [`scripts/check-formatting.sh`](../../scripts/check-formatting.sh) when the commit stages a `.kt` / `.kts`
file or a file that configures those checks (`.editorconfig`, `config/detekt/`, a `detekt-baseline.xml`,
`build-logic/`, `gradle/libs.versions.toml`, a build script).

- The checks read files on disk, not the index, so the hook first refuses:
    - a staged Kotlin file that also has unstaged changes;
    - any unstaged change to that configuration (edit, deletion, or new file not yet added).
- Fix: stage it (`git add`) or set it aside (`git stash push --keep-index --include-untracked`), then commit again.
- `./gradlew spotlessApply` fixes what ktlint can; fix the rest by hand, or suppress at the site with the reason.
- Coverage (`koverVerify`) is not checked here; it needs the whole suite and runs in CI.

**A doc comment cut off its declaration is refused** (ktlint's `kdoc` and `no-consecutive-comments`). It is
what an insertion between a function and its comment leaves: the comment then describes the wrong function. Move
the comment back, or delete a stale copy. A comment about the whole file is a block comment (`/* … */`, not
`/**`) above `package`.

Each checker has its own fixtures, which CI runs before using it:

```bash
bash scripts/test-check-commits.sh
bash scripts/test-check-formatting.sh
```

Hooks are a convenience, not the gate: CI re-checks every commit, so `--no-verify` changes nothing.

**Blame past the reformat.** The whole-repo reformat commit is listed in
[`.git-blame-ignore-revs`](../../.git-blame-ignore-revs). GitHub skips it already; locally, once:

```bash
git config blame.ignoreRevsFile .git-blame-ignore-revs
```

## 2. Commit conventions

**Conventional Commits, checked per commit** — we merge, not squash, so every commit feeds version analysis.

| Prefix                                                                   | Meaning            | Version impact              |
|--------------------------------------------------------------------------|--------------------|-----------------------------|
| `feat:`                                                                  | new feature        | **minor**                   |
| `fix:`                                                                   | bug fix            | **patch**                   |
| `perf:`                                                                  | performance fix    | **patch**                   |
| `feat!:` / `BREAKING CHANGE:` footer                                     | breaking           | **major** (minor while 0.x) |
| `refactor:` / `docs:` / `test:` / `chore:` / `ci:` / `build:` / `style:` | no behavior change | none                        |

It is `feat` / `docs`, not `feature` / `doc`.

**Scopes** are optional; when present, lower case and listed in
[`config/commit-scopes.txt`](../../config/commit-scopes.txt):

- a module's Gradle path in kebab case (`:feature:camera` → `feat(feature-camera): …`);
- `ios-app` for the Xcode host;
- a few non-module scopes (`build-logic`, `ci`, `deps`, `docs`, `format`, …).

A change that adds a module adds its scope in the same commit. Anything touching `core:crypto` needs the
`security-review` label on its PR (§3).

## 3. Branching & PRs

- **`main` is the only long-lived branch.** Feature branches → PR into `main`. Merging and releasing are separate
  events; releases are cut from `main` on demand ([`RELEASE.md`](./RELEASE.md)).
- **`main` protection:** no direct or force pushes; PRs need passing checks and an approving review; **merge
  commits, not squash**.
- Releases are tag-based, so CI never pushes to `main` and protection needs no bot bypass.
- **Security-sensitive PRs** (touching `core:crypto`, `core:storage`, the format, key lifecycle, or lock/session
  logic) carry the `security-review` label, need the maintainer's explicit review, and state which
  [`THREAT_MODEL.md`](../THREAT_MODEL.md) invariants they touch.
- External contributions follow the same rules. First-time contributors' CI runs wait for maintainer approval
  (GitHub's default — keep it).
