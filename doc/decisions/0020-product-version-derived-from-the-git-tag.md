# ADR-0020: The product version is derived from the git tag, and every component of a build reports it

| | |
|---|---|
| **Status** | Proposed |
| **Kind** | process |
| **Date** | 2026-12-20 |
| **Origin** | #60 / `doc/specs/60-product-version-from-git-tag.md` |
| **Deciders** | Ralph Gasser |

## Context

KIAR ships as one deployable built from one commit ([ADR-0003](0003-ship-one-deployable.md)), but carried five
unrelated version numbers: the git tags (newest `v1.4.1`), `1.6.0` in the Gradle build, `1.0.0` in
`kiar-ui/package.json`, a hard-coded `1.0.1` in the OpenAPI info block and `Kiar/1.0.0` in the Nominatim
`User-Agent`. None of them identified the commit. An operator could not tell which build was running, a bug report
could not be tied to a commit, and a browser could not tell whether its cached dashboard matched the server.

Custodian solved the same problem in its ADR-0027. KIAR differs in a few ways: there is no `dev` branch (branches
come off `main` and tags are set on `main`), `doc/oas.json` is downloaded from the running server by `generateOAS`,
and the Docker build context excludes `.git`.

## Decision

We set a release version in exactly one place, the git tag `vX.Y.Z`, and derive the version of every build from git
at build time. No file in the repository contains a hand-maintained product version.

- The root Gradle build computes the version with `git describe --tags --match "v[0-9]*" --dirty --always`. On a
  tagged, clean commit it is `X.Y.Z`. On any other commit it is `X.Y.Z-<commits since tag>-g<abbreviated commit>`,
  with `-dirty` for uncommitted changes, and the base is `0.0.0` when no tag is reachable. Without git metadata the
  build uses `0.0.0-unknown` instead of failing. `-PkiarVersion`, `-PkiarCommit` and `-PkiarCommittedAt` override
  the derived values. `./gradlew -q printVersion` prints the version, so CI reuses it instead of computing its own.
- The build records the **commit time**, not the build time, so that builds stay reproducible.
- Every component takes that one value: the jar manifest, a build-information resource read by the backend, the
  public `GET /api/version` endpoint (version, commit, commit time), the OpenAPI info block served at runtime
  (`info.version`, `x-commit`), the dashboard (passed to `ng build`), the Nominatim `User-Agent` and the image
  labels `org.opencontainers.image.version` and `.revision`.
- `GET /api/version` needs no session. The dashboard checks it on every page, including the login page.
- The Docker build receives version, commit and commit time as build arguments and passes them to Gradle as `-P`
  overrides. `.git` stays out of the build context.
- The committed `doc/oas.json` carries placeholders (`info.version` = `0.0.0`, `x-commit` = `unknown`), written by
  `generateOAS`, so that it changes only when the contract does. The release (#61) attaches a copy stamped with the
  release version.
- The dashboard bakes in its own version, shows it in the footer with an about dialog, and reads the server's. When
  they differ, it warns the user to reload.

The first tag cut with this scheme is `v1.6.0`, matching the version the build has reported so far.

## Consequences

**Positive**

- A release is cut by pushing a tag, with no bump commit.
- Any running server, dashboard, image or contract file can be matched to the commit that produced it.
- A browser running a stale dashboard after a deployment is told so.

**Negative**

- Builds need git history and tags: CI checks out with full depth, and a source archive without `.git` builds with
  the fallback version.
- A Docker build without the build arguments reports `0.0.0-unknown`. Local builds must pass them to get a real
  version (`doc/DOCKER.md`).
- In SemVer ordering a `git describe` version such as `1.6.0-14-g3850240a` sorts before `1.6.0`. Nothing orders
  KIAR builds automatically, so this is accepted.
- Version and commit are disclosed to anonymous callers. The repository is public, so the commit reveals nothing
  that isn't already published.

## Alternatives considered

- **A version in `gradle.properties`, bumped by a commit before each release.** Rejected: a bump commit per release,
  and the number can drift from the tag.
- **Separate versions for the UI and the API.** Rejected: KIAR ships as one deployable, so separate numbers are noise.
- **A version endpoint that requires a session.** Rejected: the dashboard could not check its version on the login
  page, and operators could not check a deployment with a plain request.
- **Sending `.git` into the Docker build context.** Rejected: every commit would invalidate the Docker layer cache,
  and the whole history would be sent to the build.
- **The real version in the committed `doc/oas.json`.** Rejected: the file would change on every commit.
- **Build time instead of commit time.** Rejected: every build would differ, and builds would not be reproducible.
