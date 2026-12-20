# One product version, derived from the git tag and reported by every component

| | |
|---|---|
| **Issue** | #60 |
| **Status** | Draft |
| **Branch** | `feature/60-product-version-from-git-tag` |
| **Plan** | `doc/plans/60-product-version-from-git-tag.md` |
| **Decisions** | ADR-0020 (proposed, see §6) |
| **Author / date** | Ralph Gasser, 2026-12-20 |

## 1. Context

KIAR ships as one deployable built from one commit ([ADR-0003](../decisions/0003-ship-one-deployable.md)), but
it has no single source for its version. Checking the issue's list against the code gives five numbers that do
not agree, and none of them identifies the commit:

| Where | What it says today | Reference |
|---|---|---|
| Git tags | Newest reachable tag `v1.4.1`; `git describe` on `main` gives `v1.4.1-113-gbd9c51f6` | `git tag`, `git describe` |
| Gradle | `version = "1.6.0"` for every subproject, with the stale comment "on dev branch this should always be release+1-SNAPSHOT" | `build.gradle.kts:47-48` |
| Jar manifest | No `Implementation-Version`; the `jar` task isn't configured | `kiar-ingest/build.gradle.kts` |
| OpenAPI info block | `version = "1.0.1"`, hard-coded, and so also in the committed contract | `kiar-ingest/src/main/kotlin/ch/pontius/kiar/Application.kt:266-271`, `doc/oas.json:5` |
| Frontend | `"version": "1.0.0"`, never displayed; the environments carry only `production` | `kiar-ui/package.json:3`, `kiar-ui/src/environments/environment*.ts` |
| Outbound `User-Agent` to Nominatim | `Mozilla/5.0 (compatible; Kiar/1.0.0; +https://www.kimnet.ch)` | `kiar-ingest/src/main/kotlin/ch/pontius/kiar/utilities/Geocoding.kt:56` |
| Docker image | No version or revision label | `Dockerfile` |

Further facts that constrain the design:

- **The Docker build has no git metadata.** `.dockerignore` excludes `.git`, and the image is built by running
  `./gradlew :kiar-ingest:installDist` inside the build stage (`Dockerfile:14-35`). A version derived from git
  inside that stage would always be the fallback. The values must reach the build stage from outside.
- **`doc/oas.json` is written by downloading the running server's document.** `generateOAS` is a `Download` task
  from `http://localhost:7070/swagger-docs` (`build.gradle.kts`, task `generateOAS`), and `openApiGenerate`
  reads the file to regenerate `kiar-ui/openapi/` (architecture §8.7, AGENTS.md). Whatever version the served
  document carries ends up in the committed file and in the generated client.
- **The API has no version prefix.** All routes sit under `/api/…` (`api/routes/Routing.kt`,
  `configureApiRoutes`), so the endpoint the issue names `GET /api/v1/version` is `GET /api/version` here.
- **Every API route except login and the OAI/SRU endpoints requires a session** (architecture §8.5,
  `api/routes/Routing.kt`). The publication endpoints are rate-limited per client when
  `publicRateLimitPerMinute > 0`.
- **The SPA is packaged into the backend** as `kiar-ui.jar` (`kiar-ui/build.gradle.kts`, task
  `packageFrontend`), so the frontend and backend of one build always come from the same commit. A mismatch can
  only come from a browser that still runs an SPA loaded from an earlier deployment.
- **`buildFrontend` runs `npm run build`** with `--configuration=production` (`kiar-ui/build.gradle.kts`). The
  dashboard has a footer (`kiar-ui/src/app/app.component.html`, `footer.title`) and a user menu, but no about
  view.
- **The configuration cache is not enabled** (`gradle.properties`), but reading git through `providers.exec`
  keeps it possible to enable later, as Custodian does.
- **Custodian solved the same problem** in its ADR-0027 and spec #134: `git describe --tags --match "v[0-9]*"
  --dirty --always --abbrev=8` in the root build, a `printVersion` task, a build-information resource read by
  the backend, a public version endpoint, placeholders in the committed `oas.json`, the version passed to
  `ng build` as a `--define`, and a reload warning in the SPA. This spec follows it except where KIAR differs
  (no `dev` branch, no `/v1` prefix, `generateOAS` instead of a dump test, `.git` excluded from the Docker build).

## 2. Goals and non-goals

**Goals**

- The git tag `vX.Y.Z` is the only place a release version is set.
- Every build, tagged or not, local, CI or Docker, has one version that is the same in every component of that
  build.
- A running server tells anyone who asks which version and commit it is.
- The dashboard shows its version and tells the user to reload when it runs against a server of another build.
- The committed `doc/oas.json` changes only when the API contract changes.

**Non-goals**

- The release workflow, the published artefacts and stamping the release `oas.json` (#61).
- The published image and its runtime behaviour (#62).
- Versioning the API separately from the product, or adding a `/v1` prefix.
- The per-class `@version` KDoc tags. They describe classes, not the product.
- Release tools (release-please, semantic-release) and changelogs.

## 3. Requirements

| # | Requirement |
|---|---|
| R1 | The root Gradle build derives the product version from git and applies it to every project. `-PkiarVersion` overrides it. |
| R2 | On a commit tagged `vX.Y.Z` with a clean tree, the version is `X.Y.Z`. |
| R3 | On any other commit the version has the `git describe` form `X.Y.Z-<commits since tag>-g<abbreviated commit>`, with `-dirty` when the tree has uncommitted changes. Without a reachable tag the base is `0.0.0`. Without git metadata the build succeeds with the fallback `0.0.0-unknown`. |
| R4 | The build records the full commit SHA and the commit time (not the build time) next to the version. `-PkiarCommit` and `-PkiarCommittedAt` override them. Without git they are `unknown` and the epoch. |
| R5 | `./gradlew -q printVersion` prints only the version. |
| R6 | The backend reads version, commit and commit time from a build-information resource generated by Gradle, so that it reports the same values from the distribution, from class files and in tests. The jar manifest carries `Implementation-Version`. |
| R7 | `GET /api/version` returns `version`, `commit` and `committedAt` without a session. It is described in the OpenAPI document and covered by the public rate limit like the other public routes. |
| R8 | The OpenAPI document served at runtime carries the build version in `info.version` and the commit in an `x-commit` field. |
| R9 | `generateOAS` writes placeholders for `info.version` and `x-commit`, so that regenerating `doc/oas.json` on another commit without an API change gives a byte-identical file. |
| R10 | `buildFrontend` passes the version to the Angular build. A frontend built outside Gradle (`ng serve`, `ng test`) reports a fixed development marker. `kiar-ui/package.json` declares `0.0.0`. |
| R11 | The dashboard footer shows the frontend version. An about view, reachable without logging in, shows the frontend version, the server version, the commit and the commit time. |
| R12 | The dashboard compares its own version with the server's at start and when the tab becomes visible again. When they differ it shows a persistent warning asking the user to reload, with a reload action. No warning is shown when the frontend carries the development marker. New text is in `en.json` and `de.json`. |
| R13 | The Nominatim `User-Agent` reports the product version. |
| R14 | The Docker build receives version, commit and commit time as build arguments, passes them to Gradle, and sets the image labels `org.opencontainers.image.version` and `org.opencontainers.image.revision`. Without the arguments the image builds with the fallback values. |
| R15 | No file in the repository contains a hand-maintained product version. The architecture record and `doc/DOCKER.md` describe the scheme. |

## 4. Design outline

**Build (root `build.gradle.kts`).** A small `git(…)` helper runs git through `providers.exec` and returns
`null` on any failure. The version is `-PkiarVersion`, else the `git describe` output mapped as in R2/R3, else
`0.0.0-unknown`. Commit (`git rev-parse HEAD`) and commit time (`git log -1 --format=%cI`, as UTC instant) are
derived the same way, with their own overrides (R4). The values replace `version = "1.6.0"` for all subprojects
and are offered as extra properties. `printVersion` prints the version (R5).

**Backend (`kiar-ingest`).** A Gradle task generates `kiar-build.properties` (`version`, `commit`,
`committedAt`) into a generated-resources folder that is part of the main source set, with the three values as
task inputs (R6). The `jar` task sets `Implementation-Version`. A `BuildInfo` object reads the resource once.
A new public handler serves it as a `BuildInfo` DTO at `GET /api/version`, registered next to `session/login`
and inside the public rate limit (R7). `Application.kt` takes `info.version` from `BuildInfo` and adds
`x-commit` (R8). `Geocoding` builds its `User-Agent` from `BuildInfo` (R13).

**OpenAPI document in the repository.** `generateOAS` keeps downloading from the running server, then replaces
`info.version` with `0.0.0` and `x-commit` with `unknown` before the file is written (R9). The generated client
is regenerated once from that document, because the new endpoint changes the contract. #61 stamps the release
values into the attached copy.

**Frontend (`kiar-ui`).** `buildFrontend` passes the version to `ng build` as a `--define` (as Custodian does),
with the CLI invoked through node so that quoting behaves the same on Windows and Linux. A small
`build-version.ts` reads the define and falls back to the development marker (R10). A root service loads
`/api/version` through the generated client, keeps it in a signal and runs the comparison of R12. The warning
is a persistent bar (a `MatSnackBar` without timeout, or a banner below the toolbar; a plan detail) with a
reload action. The footer shows the frontend version, and clicking it opens an about dialog (R11). Translation
keys go into `en.json` and `de.json`.

**Docker.** `Dockerfile` declares `ARG KIAR_VERSION`, `KIAR_COMMIT` and `KIAR_COMMITTED_AT` in the build stage
and passes the non-empty ones to Gradle as `-P` overrides. The runtime stage repeats the version and commit
arguments for the OCI labels (R14). `docker-compose.build.yml` passes them from the environment, and
`doc/DOCKER.md` shows how to fill them from `printVersion`. #61 passes the same values in the workflow.

**Invariants touched**

- *API contract (AGENTS.md):* a new route and DTO. `doc/oas.json` and `kiar-ui/openapi/` are regenerated with
  `generateOAS` and `openApiGenerate`, never edited by hand.
- *Route authorization (architecture §8.5):* one new route without a session. It discloses the version and the
  commit to anonymous callers, which is the purpose of the issue. The repository is public. §8.5 is updated.
- *UI text in both `en.json` and `de.json` (AGENTS.md):* new keys for the footer, the about dialog and the
  warning; `npm run i18n:check` must pass.
- *`Schema.kt`:* none.

## 5. Acceptance criteria

| # | Criterion | Proves |
|---|---|---|
| A1 | A build of a scratch commit tagged `vX.Y.Z` reports `X.Y.Z` in the jar manifest, `GET /api/version`, the served `info.version`, the dashboard footer and the about view. | R1, R2, R6, R7, R8, R11 |
| A2 | A build of an untagged commit reports the `git describe` form, the same in every place of A1. With an uncommitted change it ends in `-dirty`. | R1, R3 |
| A3 | A build of a source copy without `.git` succeeds and reports `0.0.0-unknown`; with `-PkiarVersion=9.9.9` it reports `9.9.9`. | R1, R3, R4 |
| A4 | `./gradlew -q printVersion` prints the version and nothing else. | R5 |
| A5 | `GET /api/version` without a session answers 200 with `version`, `commit` (full SHA) and `committedAt` (the commit's time); the route is in the OpenAPI document. | R4, R7 |
| A6 | A unit test reads the build information from class files and gets the values Gradle derived, not a default. | R6 |
| A7 | Running `generateOAS` on two commits without an API change yields byte-identical `doc/oas.json` files with the placeholders; the served document carries the real version and `x-commit`. | R8, R9 |
| A8 | In the running dashboard, after the server is restarted with a different version, returning to the tab shows the reload warning; reloading clears it. With equal versions, or under `ng serve`, no warning is shown. | R10, R12 |
| A9 | Nominatim requests carry `Kiar/<version>` in the `User-Agent`. | R13 |
| A10 | An image built with the three build arguments carries them in `GET /api/version` and in the labels `org.opencontainers.image.version` and `.revision`; an image built without them reports `0.0.0-unknown`. | R14 |
| A11 | `git grep` finds none of `"1.6.0"` (as product version), `version = "1.0.1"`, `Kiar/1.0.0`, and `kiar-ui/package.json` declares `0.0.0`. The architecture record and `doc/DOCKER.md` describe the scheme. | R10, R15 |
| A12 | `npm run i18n:check` passes, and `./gradlew :kiar-ingest:build` passes with JDK 21. | R11, R12 |

## 6. Decisions needed

- [ ] **D1 — The product version comes from the git tag** (Custodian ADR-0027, without its merge-back step,
      since KIAR has no `dev` branch). Non-tag builds use the `git describe` form. Accepted consequence: in SemVer
      ordering `1.4.1-113-g…` sorts before `1.4.1`; nothing orders KIAR builds automatically.
      → ADR-0020, recommended.
- [ ] **D2 — The version endpoint is anonymous.** Recommended, so that the dashboard can check its version on
      the login page and operators can check a deployment with `curl`. It discloses version and commit; the
      repository is public. Alternative: require a session, and show the version only after login. → ADR-0020.
- [ ] **D3 — How the Docker build gets the version.** Recommended: build arguments passed to Gradle as `-P`
      overrides, with the fallback when they are missing. Alternative: send `.git` into the build context, which
      makes every commit invalidate the Docker layer cache and adds the whole history to the context.
      → ADR-0020.
- [ ] **D4 — Placeholders in the committed `doc/oas.json`** (`info.version` = `0.0.0`, `x-commit` = `unknown`),
      written by `generateOAS`. Recommended; the real values appear only at runtime and in the release asset
      (#61). → ADR-0020.
- [ ] **D5 — Commit time, not build time,** so builds stay reproducible. Recommended. → ADR-0020.

D1–D5 are parts of one decision and are recorded together in ADR-0020 once settled.

## 7. Open questions

- **Q1** — What is the first tag cut with this scheme: `v1.5.0`, or `v1.6.0` to match what the build has
  claimed so far? Nothing in this change depends on it, but untagged builds report `1.4.1-…` until the next tag
  exists, which looks older than the `1.6.0` reported today.
- **Q2** — Is the footer plus an about dialog opened from it the right place for the version, or should the
  about entry sit in the user menu, as in Custodian? (The user menu is shown only after login, and R11 asks for
  the view to be reachable without one.)

## 8. Review log

| Date | Reviewer | Outcome |
|---|---|---|
| | | |
