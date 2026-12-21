# ADR-0021: Releases are cut by pushing a version tag, and a workflow builds, checks and publishes them

| | |
|---|---|
| **Status** | Proposed |
| **Kind** | process |
| **Date** | 2026-12-21 |
| **Origin** | #61 / `doc/specs/61-release-workflow.md` |
| **Deciders** | Ralph Gasser |

## Context

KIAR Ingester had tags but no releases: every artefact a deployment used was built by hand, and nobody could tell
which commit a deployed build came from. ADR-0020 made the git tag the only place a version is set. The image (#62)
runs as the owner of the mapped host folders and is meant to be pulled, not built. What was missing is a release
process that turns a tag into published artefacts the same way every time.

The image is built entirely inside Docker (the build context has no `.git`, so the version comes in as build
arguments). The repository is public, and the backend tests run only in `./gradlew :kiar-ingest:build`.

## Decision

We cut a release by pushing a tag `vX.Y.Z` on `main`. A GitHub Actions workflow (`.github/workflows/release.yml`)
then builds, checks and publishes it. Nothing else publishes artefacts.

- **Only tags release.** The tag must match `vX.Y.Z` (digits only), its commit must be on `main`, and it must build as
  exactly `X.Y.Z` (`printVersion`). There are no snapshot images and no pre-release tags. A manual run for an existing
  tag repeats a release.
- **Check before publishing.** The workflow runs the backend build with its tests, builds the image and runs
  `docker/smoke-test.sh` against it before anything is pushed or released.
- **The image is built by the `Dockerfile`,** exactly as `doc/DOCKER.md` tells operators to build it, not assembled
  from the runner's distribution. Releases compile twice; in return there is one way to build the image.
- **`linux/amd64` only.** Other platforms are added when someone needs them.
- **The GHCR package `ghcr.io/pontiussoftware/kiar-ingester` is public,** like the repository. If the first push
  creates it private, an organisation owner switches it once.
- **Moving tags follow the highest release in their scope:** `X.Y` the highest patch of `X.Y`, `X` the highest
  release of `X`, `latest` the highest release overall. A patch for an older line never takes over `latest`.
- **The GitHub release** carries notes generated from the pull requests merged since the previous release tag,
  grouped by label, and the assets `kiar-ingest-bin.zip`, `kiar-ingest-bin.tar` and `oas.json` stamped with the
  release version and commit. Re-running replaces the assets and keeps the notes.
- **Changes to the release path are tried in their pull request.** A dry run, limited to changes of the workflow,
  the `Dockerfile` and `docker/`, builds and checks everything but publishes nothing.

## Consequences

**Positive**

- A release is one `git push` of a tag, and every release is built and checked the same way.
- A release whose tests or image fail publishes nothing.
- Operators pull a public image whose tags and labels name the version and commit.

**Negative**

- A release takes longer than a hand build, because it compiles twice and runs the smoke test.
- The dry run is not a general CI: pull requests that don't touch the release path are still checked only by hand.
- Only `amd64` hosts can run the published image.
- No checksums or signatures are published for the archives or the image.

## Alternatives considered

- **Releasing from `main` on every merge (snapshot images).** Rejected: releases should be deliberate, and per-commit
  images can be added later.
- **Assembling the image from the runner's distribution.** Rejected: it would need a second Dockerfile or build path
  that differs from what operators build locally.
- **Multi-arch images (`amd64` and `arm64`).** Rejected for now: the Gradle and Node stage under QEMU multiplies the
  build time, and no deployment needs `arm64` yet.
- **Always moving `X.Y`, `X` and `latest`.** Rejected: a patch for an older line would become `latest`.
- **No dry run; the first tag is the first run.** Rejected: a broken workflow would only show on a real release.
- **Docker Hub instead of GHCR.** Rejected: it needs a separate account and secrets, while GHCR works with
  `GITHUB_TOKEN`.
