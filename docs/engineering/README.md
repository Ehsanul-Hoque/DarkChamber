# DarkChamber — Engineering Guide

> How the codebase is built and maintained — as opposed to *what it does* ([`../../ROADMAP.md`](../../ROADMAP.md)),
> *how it's designed* ([`../ARCHITECTURE.md`](../ARCHITECTURE.md)), or *what it defends against*
> ([`../THREAT_MODEL.md`](../THREAT_MODEL.md)).

Read in order when onboarding:

| Doc                            | Covers                                                                                                       |
|--------------------------------|--------------------------------------------------------------------------------------------------------------|
| [`MODULES.md`](./MODULES.md)   | each module, the api/impl split, feature layers, Gradle + Konsist rules, convention plugins, version catalog |
| [`PATTERNS.md`](./PATTERNS.md) | DI, navigation & the session gate, presentation, logging, error handling, user-facing copy                   |
| [`TESTING.md`](./TESTING.md)   | security gates (format vectors, migrations), coverage, quality tools, device checks, UI and copy tests       |
| [`WORKFLOW.md`](./WORKFLOW.md) | git hooks, commit conventions, branching & PR rules                                                          |
| [`RELEASE.md`](./RELEASE.md)   | CI workflows, tag-based versioning, release scripts, secrets, supply chain, reproducible builds              |

Governing principles:

- **Clean architecture** — dependencies point inward; `domain` knows nothing of `data` or `presentation`.
- **Strict module isolation** — enforced by the Gradle graph and Konsist, not by convention.
- **Security invariants are tests** — "plaintext never touches shared storage" and "all crypto goes through
  `core:crypto`" fail the build, not just review.
- **TDD** — tests before implementation; per-module coverage floors in CI, `core:crypto` headed for ~100%.
- **Automate the boring, gate the risky** — formatting, linting, architecture rules and versioning are automated;
  `main` only advances through reviewed PRs.
- **v1 ships with no `INTERNET` permission** —
  [`../ADR/ADR-004-no-internet-permission-v1.md`](../ADR/ADR-004-no-internet-permission-v1.md).
