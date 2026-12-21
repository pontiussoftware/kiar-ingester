# Release workflow: publish image, archives, oas.json and notes on a vX.Y.Z tag

| | |
|---|---|
| **Issue** | #61 |
| **Status** | Draft |
| **Branch** | `feature/61-release-workflow` |
| **Plan** | `doc/plans/61-release-workflow.md` |
| **Decisions** | ADR-0021 (proposed, see §6) |
| **Author / date** | Ralph Gasser, 2026-12-21 |

## 1. Context

KIAR Ingester has no release process. Everything a deployment uses is built by hand on a developer's machine. The
issue asks that pushing a tag `vX.Y.Z` be the whole release. Checking that against the repository:

| Fact | Reference |
|---|---|
| No workflows: `.github/` holds only the issue templates and the PR template | `.github/` |
| No GitHub releases; tags `v1.2.0` … `v1.4.1` and a malformed `v.1.3.0` | `gh release list`, `git tag` |
| The version is derived from git; `./gradlew -q printVersion` prints it, `-PkiarVersion`, `-PkiarCommit`, `-PkiarCommittedAt` override it. Only tags matching `v[0-9]*` count. | `build.gradle.kts` (ADR-0020) |
| The image is built entirely inside Docker: Gradle runs in the build stage, because the build context has no `.git`. The version reaches it as build arguments `KIAR_BUILD_VERSION`, `KIAR_BUILD_COMMIT` and `KIAR_BUILD_COMMITTED_AT`, which also set the OCI labels `version` and `revision`. | `Dockerfile`, `doc/DOCKER.md` |
| `docker/smoke-test.sh <image>` checks an image against its runtime contract (runtime user, start-up checks) using only Docker and bash | `docker/smoke-test.sh` (#62) |
| The distribution archives are `kiar-ingest-bin.zip` and `kiar-ingest-bin.tar` | `kiar-ingest/build.gradle.kts` (`distZip`, `distTar`) |
| The committed `doc/oas.json` carries the placeholders `0.0.0` / `unknown`; a release copy must be stamped | `build.gradle.kts` (`generateOAS`), ADR-0020 |
| Compose pulls `ghcr.io/pontiussoftware/kiar-ingester:${KIAR_VERSION:-latest}`; `doc/DOCKER.md` promises tags `X.Y.Z`, `X.Y`, `X` and `latest`, and says the release notes describe manual migrations | `docker-compose.yml`, `doc/DOCKER.md` (*Versions*, *Upgrading*) |
| Pull requests describe migrations in their body (PR template checklist) | `.github/PULL_REQUEST_TEMPLATE.md` |
| Labels available for grouping notes: `enhancement`, `bug`, `documentation`, `decision` and others | `gh label list` |
| #62 left two checks to this issue: pulling the published image (A8, A10 of #62) | `doc/plans/62-published-docker-image.md` |

Further facts that constrain the design:

- **A `workflow_dispatch` trigger only exists once the workflow file is on the default branch.** Before the merge,
  the workflow can be exercised only by events on the branch itself (push, pull request).
- **Backend tests run only in `./gradlew :kiar-ingest:build`** on the developer's machine; the Docker build runs
  `installDist`, which skips them. The frontend has no runnable tests (#67).
- **Custodian's `release.yml`** (pontiussoftware/custodian) is the reference: full-depth checkout, version from
  `printVersion` checked against the tag, `docker/metadata-action` for tags and labels, `jq` to stamp `oas.json`,
  `gh release upload --clobber`. KIAR differs: the image is built by the Dockerfile rather than from the runner's
  distribution, there are no Maven artefacts, and releases come only from tags.

## 2. Goals and non-goals

**Goals**

- Pushing a tag `vX.Y.Z` on `main` publishes the release: image, archives, `oas.json` and notes.
- Nothing is published when the tag doesn't build as exactly its version, or when the tests or the image checks
  fail.
- A failed or partial release can be repeated for the same tag without errors.
- The steps to cut a release are written down.

**Non-goals**

- Version derivation (#60) and the image's runtime behaviour (#62).
- A CI workflow for pull requests and branches.
- Maven artefacts, and images for branches or untagged commits.
- Pre-release tags (`v1.6.0-rc.1`) and back-port releases on older lines are not automated beyond what R7 says
  about moving tags.
- Signing images or archives, SBOMs and provenance attestations.

## 3. Requirements

| # | Requirement |
|---|---|
| R1 | `.github/workflows/release.yml` runs on a pushed tag matching `vX.Y.Z` (digits only) and on a manual run that names such a tag. Other tags start nothing. |
| R2 | The workflow checks out the tag with full history and takes the version from `printVersion`. It fails before building anything when that version isn't exactly `X.Y.Z` of the tag, or when the tagged commit isn't reachable from `main`. |
| R3 | It runs `./gradlew :kiar-ingest:build` (backend tests included) with JDK 21 before anything is published. |
| R4 | It builds the image from the `Dockerfile` with the build arguments `KIAR_BUILD_VERSION`, `KIAR_BUILD_COMMIT` and `KIAR_BUILD_COMMITTED_AT`, and runs `docker/smoke-test.sh` against it before it is pushed. |
| R5 | It pushes the image to `ghcr.io/pontiussoftware/kiar-ingester` for `linux/amd64` with the tag `X.Y.Z`, and with the OCI labels `version` (= `X.Y.Z`), `revision` (= commit) and `source` (= the repository). |
| R6 | The image package is public, so `docker pull` works without logging in. |
| R7 | The moving tags `X.Y`, `X` and `latest` are set only when the release is the highest released version in that scope: `X.Y` for the highest patch of `X.Y`, `X` for the highest of `X`, `latest` for the highest overall. A branch never moves them. |
| R8 | It creates the GitHub release `vX.Y.Z`, titled `KIAR Ingester X.Y.Z`, with notes generated from the pull requests merged since the previous `vX.Y.Z` tag and grouped by label (`.github/release.yml`). |
| R9 | It attaches `kiar-ingest-bin.zip`, `kiar-ingest-bin.tar` and `oas.json`; `oas.json` is `doc/oas.json` of the tag with `info.version` = `X.Y.Z` and `info.x-commit` = the commit. |
| R10 | Publishing happens only after R2–R4 succeeded: no image tag, release or asset exists for a run that failed before that point. |
| R11 | Re-running for the same tag (re-run of the job, or a manual run) replaces the image tags and the release assets without errors, and keeps an existing release's notes. |
| R12 | The workflow runs with the least permissions it needs (`contents: write`, `packages: write`), uses `GITHUB_TOKEN` only, and pins third-party actions to a major version. |
| R13 | Changes to the workflow, the `Dockerfile` or `docker/` can be exercised in their pull request without publishing anything (see D4). |
| R14 | `doc/RELEASING.md` describes how to cut a release, what it publishes, how to repeat it, and the one-time setup (package visibility). `doc/DOCKER.md` and `doc/process.md` point to it, and the *Upgrading* section says where migrations are described. |

## 4. Design outline

**Trigger and version.** `on.push.tags: ['v[0-9]+.[0-9]+.[0-9]+']` and `workflow_dispatch` with an input `tag`. The
job resolves the tag (from the ref or the input), checks out `refs/tags/<tag>` with `fetch-depth: 0`, checks the
format and that the commit is an ancestor of `origin/main`, and compares `printVersion` with the tag (R1, R2). The
version, commit and commit time are derived once and passed to every later step, as in Custodian, so a later
`npm install` that touches `package-lock.json` can't turn them `-dirty`.

**Gates.** `./gradlew :kiar-ingest:build -PkiarVersion=…` (R3). Then `docker/build-push-action` with `load: true`
and `push: false` builds the image locally with the three build arguments, and `docker/smoke-test.sh` runs against
it (R4). The distribution archives come from the Gradle build of R3 (`distZip`, `distTar`); `oas.json` is stamped
with `jq` (R9). Nothing has been published so far (R10).

**Publish.** Log in to GHCR with `GITHUB_TOKEN`. `docker/metadata-action` computes the tags and labels: the exact
tag always, and `X.Y`, `X` and `latest` only when a shell step comparing the tag with `git tag --list 'v*.*.*'
--sort=-v:refname` says it is the highest in that scope (R7). The same build is pushed (the build cache makes the
second `build-push-action` call cheap) (R5). The release is created with `gh release create <tag> --verify-tag
--title … --generate-notes --notes-start-tag <previous tag>` when it doesn't exist yet, and the assets are uploaded
with `gh release upload --clobber` (R8, R9, R11). `.github/release.yml` maps `enhancement` → *Features*, `bug` →
*Fixes*, `documentation` → *Documentation*, everything else → *Other changes*.

**Pull-request dry run (R13, D4).** A `pull_request` trigger limited to `paths: [.github/workflows/release.yml,
Dockerfile, docker/**]` runs the same job with a computed version and skips every publishing step. This is how
the workflow is exercised before it reaches `main`.

**Visibility (R6, D3).** A container package published by a workflow is linked to the repository through the
`source` label. Whether it starts public is checked on the first release; if not, an organisation owner sets it
to public once in the package settings. `doc/RELEASING.md` records this.

**Invariants touched**

- *Agent attribution (AGENTS.md):* the workflow, the release title and the notes carry no agent attribution.
- API contract, route authorization, UI text, `Schema.kt`: none.

## 5. Acceptance criteria

| # | Criterion | Proves |
|---|---|---|
| A1 | The pull request's dry run passes: build with tests, image build, smoke test; no package version, tag or release is created. | R3, R4, R10, R13 |
| A2 | Pushing `v1.6.0` on `main` after the merge produces the release `v1.6.0` titled `KIAR Ingester 1.6.0`, with grouped notes of the pull requests since `v1.4.1`, and the assets `kiar-ingest-bin.zip`, `kiar-ingest-bin.tar` and `oas.json` (`info.version` = `1.6.0`, `info.x-commit` = the tag's commit). | R1, R8, R9 |
| A3 | `docker pull ghcr.io/pontiussoftware/kiar-ingester:1.6.0` works without logging in; `1.6`, `1` and `latest` point to the same digest; the labels name `1.6.0`, the commit and the repository; `docker compose pull && docker compose up -d` with `KIAR_VERSION=1.6.0` runs it (the open checks of #62). | R5, R6, R7 |
| A4 | A tag that doesn't match `vX.Y.Z` starts no run; a manual run for a tag whose commit isn't on `main`, or which builds as another version, fails before any build and publishes nothing. | R1, R2, R10 |
| A5 | Re-running the release of A2 succeeds, replaces the assets and keeps the notes. | R11 |
| A6 | `release.yml` declares only `contents: write` and `packages: write`, uses no secret other than `GITHUB_TOKEN`, and every third-party action is pinned to a major version. | R12 |
| A7 | The moving-tag rule decides correctly for: the highest release; a patch of an older minor line (`X.Y` moves, `X` and `latest` stay); a patch of an older major line (only `X.Y` moves). Shown by running the decision script against a scratch tag list. | R7 |
| A8 | `doc/RELEASING.md` exists and is linked from `doc/DOCKER.md` and `doc/process.md`. | R14 |

A2, A3 and A5 can only be checked after the merge, on the first real tag. A failing test and a broken image
(R3, R4) are checked in the dry run by a throwaway commit on the branch, reverted afterwards.

## 6. Decisions needed

- [ ] **D1 — Releases are cut only by pushing a `vX.Y.Z` tag on `main`.** No snapshot images, no pre-release
      tags; the tag must build as exactly its version. → ADR-0021, recommended.
- [ ] **D2 — Image platforms.** Recommended: `linux/amd64` only. Multi-arch would build the Gradle and Node stage
      under QEMU, which multiplies the build time; `arm64` can be added when someone needs it. → ADR-0021.
- [ ] **D3 — The GHCR package is public**, matching the public repository. If it isn't public after the first
      push, an organisation owner switches it once by hand. → ADR-0021.
- [ ] **D4 — How to exercise the workflow before merging.** Recommended: a `pull_request` dry run limited to
      changes of the workflow, `Dockerfile` and `docker/` that builds and checks but publishes nothing. It is not a
      general CI (a non-goal). Alternative: no dry run; the first real tag is the first run, with repeat runs as
      the fallback. → ADR-0021.
- [ ] **D5 — The image is built by the `Dockerfile`, not assembled from the runner's distribution.** Recommended:
      the published image is then exactly what `doc/DOCKER.md` tells people to build locally, at the cost of
      compiling twice per release (once with tests on the runner, once in the image build). → ADR-0021.

D1–D5 are recorded together in ADR-0021 once settled.

## 7. Open questions

- **Q1** — Moving tags (R7): is the "highest in scope" rule wanted, or is it simpler to say KIAR releases only
  forward and always move `X.Y`, `X` and `latest`?
- **Q2** — Should the release attach SHA-256 checksums of the archives (`SHA256SUMS`)? It's cheap to add, but
  the issue doesn't ask for it, so it isn't a requirement yet.

## 8. Review log

| Date | Reviewer | Outcome |
|---|---|---|
| | | |
