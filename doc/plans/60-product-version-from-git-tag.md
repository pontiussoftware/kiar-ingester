# Plan: One product version, derived from the git tag and reported by every component

| | |
|---|---|
| **Issue** | #60 |
| **Spec** | `doc/specs/60-product-version-from-git-tag.md` |
| **Status** | Done |
| **Author / date** | Ralph Gasser, 2026-12-20 |

## Approach

The work starts in the root Gradle build, because every other step consumes the derived values. Deriving them
from git on Windows, on Linux, without `.git` and with overrides is the main risk, so `printVersion` is checked
against all four cases first. Next comes the backend: the build-information resource, its unit test and the
version endpoint. The contract changes once, so `doc/oas.json` and the generated client are regenerated a
single time, after the placeholder step of `generateOAS` exists. The dashboard follows, built on the generated
client. Docker and the documentation come last, once the values they pass and describe exist. Custodian's
implementation (#134) is reused where KIAR's structure allows.

## Steps

### 1. Version derived in the root build — covers R1, R2, R3, R4, R5

- [x] `build.gradle.kts`:
  - a `git(…)` helper through `providers.exec` that returns `null` on any failure;
  - `kiarVersion` from `-PkiarVersion`, else `git describe --tags --match "v[0-9]*" --dirty --always --abbrev=8`
    mapped as in R2/R3 (`v` removed; a bare commit becomes `0.0.0-g<commit>`), else `0.0.0-unknown`;
  - `kiarCommit` (`git rev-parse HEAD`, else `unknown`) and `kiarCommittedAt` (`git log -1 --format=%cI` as UTC
    instant, else the epoch), each with its `-P` override;
  - `version = kiarVersion` for all projects, replacing `"1.6.0"` and its stale comment; commit and commit time
    as extra properties;
  - a `printVersion` task in group `help`.
- [x] Verify (A2, A3, A4):
  - `./gradlew -q printVersion` prints `1.4.1-<n>-g<commit>`, and with an uncommitted change `…-dirty`;
  - on a scratch tag `v9.8.7` on a clean commit it prints `9.8.7` (tag deleted afterwards);
  - `-PkiarVersion=9.9.9` prints `9.9.9`;
  - a copy of the sources without `.git` (scratchpad) prints `0.0.0-unknown`.
- [x] Result: `1.4.1-116-gd3e08a94-dirty` with the change, `1.4.1-117-g116d866d` on a clean scratch commit, `9.8.7`
  with the scratch tag, `9.9.9` with the override (a blank override is ignored), `0.0.0-unknown` without `.git`.
  The module sees the commit and the commit time as UTC instant.

### 2. Build information in the backend — covers R4, R6, R13

- [x] `kiar-ingest/build.gradle.kts`:
  - a `generateBuildInfo` task that writes `kiar-build.properties` (`version`, `commit`, `committedAt`) into
    `build/generated/resources/buildinfo`, with the three values as task inputs;
  - that folder added to the main source set's resources, so that class files, tests and the distribution read
    the same file;
  - `jar` manifest with `Implementation-Title` and `Implementation-Version`.
- [x] `BuildInfo` object (read once from the resource; fallback values only if the resource is missing).
- [x] `utilities/Geocoding.kt`: `User-Agent` built from `BuildInfo.version`.
- [x] Test: `BuildInfoTest` compares `BuildInfo` with the values Gradle passes to the test task as system
  properties, and checks that none of them is a fallback value when the build runs in a git checkout (A6).
- [x] Verify: `./gradlew :kiar-ingest:test --tests '*BuildInfoTest'`; `unzip -p` of the jar shows the manifest.
- [x] Result: `BuildInfoTest` 2 tests, 0 failures. The jar is named after the version and its manifest says
  `Implementation-Title: kiar-ingest`, `Implementation-Version: 1.4.1-117-g035a639c-dirty`;
  `kiar-build.properties` in the jar carries the same values as the build. Nothing refers to the jar by name.
  The Nominatim `User-Agent` takes `BuildInfo.CURRENT.version`; A9 is confirmed in the running server (step 3).

### 3. Version endpoint and OpenAPI info — covers R7, R8

- [x] `api/model/…`: a serializable `BuildInfo` response DTO (`version`, `commit`, `committedAt`).
- [x] New handler with a `…Doc` (tag `Info` or similar) for `GET /api/version`, registered in
  `configureApiRoutes` inside the `publication` block's rate-limit wrapping (or its own `rateLimit` block with
  the same condition), outside `authorized(…)`. Comment marks it as public.
- [x] `Application.kt`: `info.version` from `BuildInfo`, and `x-commit` in the info block. If `OpenApiInfo`
  can't carry an extension, add it in `serializeOpenApiDoc`.
- [x] `doc/architecture.md` §8.5: the version route joins the routes without a session.
- [x] Verify: start the server (`installDist`, then `java -cp lib/*`), `curl /api/version` without a cookie
  answers 200 with the values of step 1 (A5); `/swagger-docs` shows `info.version` and `x-commit` (part of A7).
- [x] Result: `GET /api/version` without a cookie answered 200 with
  `{"version":"1.4.1-118-gc499dea6-dirty","commit":"c499dea6…","committedAt":"2026-12-20T07:50:49Z"}`, and
  `/api/users` still answered 401. `/swagger-docs` carries the same version in `info.version`, the commit in
  `info.x-commit` (through `OpenApiInfo.extensions`, so `serializeOpenApiDoc` is unchanged), and the route under
  the tag `Info` with the `BuildInfo` schema. The route is registered in the `publication` block, so it shares
  the public rate limit. A9 (Nominatim `User-Agent`) is confirmed from the code and `BuildInfoTest`, not with a
  live request, to avoid sending test traffic to the public Nominatim service.

### 4. Placeholders in the committed contract, client regenerated — covers R9

- [x] `build.gradle.kts`, `generateOAS`: after the download, replace `info.version` with `0.0.0` and `x-commit`
  with `unknown` (parse and rewrite the JSON, keeping the formatting the server produces, so the file doesn't
  churn).
- [x] With the server of step 3 running: `./gradlew generateOAS`, then `./gradlew openApiGenerate` as a separate
  run. `doc/oas.json` and `kiar-ui/openapi/` are regenerated, never edited.
- [x] Verify (A7): restart the server built with `-PkiarVersion=1.2.3`, run `generateOAS` again, and
  `git diff --exit-code doc/oas.json` shows no change.
- [x] Result: the replacement is textual (the first `"version"` after `"info"`, and exactly one `x-commit`), so the
  server's formatting stays. The `doc/oas.json` diff holds only the placeholders, `/api/version` and the
  `BuildInfo` schema. A server built with `-PkiarVersion=1.2.3 -PkiarCommit=0123…` gave a byte-identical file
  (A7). The client diff is the new `InfoService` and `BuildInfo` model, their registration, and the
  generator's own version strings in `kiar-ui/openapi/README.md` and `package.json`
  (`0.0.0-SNAPSHOT.<timestamp>`, from `snapshot = true`).

### 5. Version passed to the dashboard — covers R10

- [x] `kiar-ui/build.gradle.kts`, `buildFrontend`: run the Angular CLI through node with
  `--define KIAR_VERSION='<version>'` and the version as task input (as Custodian does, so that quoting is the
  same on Windows and Linux). The arguments otherwise stay as today.
- [x] `src/environments/build-version.ts`: reads the define, falls back to the development marker `dev` (a
  `declare const` plus `typeof` guard).
- [x] `kiar-ui/package.json`: `"version": "0.0.0"`.
- [x] Verify: `./gradlew :kiar-ui:buildFrontend`, then the define value appears in the built bundle; `ng build`
  without Gradle still succeeds with `dev`.
- [x] Result: `./gradlew :kiar-ui:buildFrontend` and a plain `npm run build` both succeed. `package.json` and the
  root entries of `package-lock.json` say `0.0.0`. The version does not show up in the bundle yet, because nothing
  imports `build-version.ts` until step 6 and the bundler drops it; checking the value in the bundle moves to
  step 6.

### 6. Footer, about dialog and reload warning — covers R11, R12

- [x] A root service (`services/version.service.ts`) loads `/api/version` through the generated client into a
  signal, at start and on `visibilitychange` to visible. A pure function decides whether to warn (versions
  differ and the frontend isn't `dev`).
- [x] `app.component`: footer shows `KIAR <version>` as a button that opens an about dialog with the frontend
  version, server version, commit and commit time. The warning is a `MatSnackBar` without timeout and with a
  reload action, opened once per difference.
- [x] `en.json` and `de.json`: new keys for the footer, dialog and warning.
- [x] Test: a spec for the warn decision and the service (equal, different, `dev`) if `npm test` runs in this
  environment; otherwise recorded as a deviation and covered by the manual check.
- [x] Verify (A8, A12): `npm run i18n:check`; run the server, open the dashboard, restart the server with
  `-PkiarVersion` changed, return to the tab: the warning appears and reload clears it; under `ng serve` no
  warning.
- [x] Result (in Chrome, against the installed distribution):
  - the login page footer shows `Version 1.4.1-122-g44449f3c-dirty`; the about dialog shows the same dashboard and
    server version, the full commit and the commit time, and no warning is shown;
  - after the server was rebuilt and restarted as `9.9.9` with the tab open, a `visibilitychange` event (fired in
    the page, because the browser automation opened its second tab in the background and the first never became
    hidden) showed the warning "This dashboard (1.4.1-122-g44449f3c-dirty) is older or newer than the server
    (9.9.9)…" with *Reload*;
  - *Reload* loaded the new dashboard: footer `Version 9.9.9`, no warning.
  - The `dev` case (no warning under `ng serve`) is covered by `isVersionMismatch` and was not run live.
  - The bundle built by Gradle contains the version string (the check deferred from step 5).

### 7. Docker build arguments and labels — covers R14

- [x] `Dockerfile`: `ARG KIAR_VERSION`, `KIAR_COMMIT`, `KIAR_COMMITTED_AT` in the build stage, passed to Gradle
  as `-P…` only when non-empty; in the runtime stage `ARG KIAR_VERSION`/`KIAR_COMMIT` and `LABEL
  org.opencontainers.image.version` and `.revision` (fallback values when empty).
- [x] `docker-compose.build.yml`: `build.args` from the environment.
- [x] Verify (A10): build with the three arguments from `printVersion` and `git`, then `/api/version` and
  `docker inspect` labels; build without them reports `0.0.0-unknown`.
- [x] Result: with the arguments from `printVersion`, `git rev-parse HEAD` and `git log -1 --format=%cI`, the image
  reports `1.4.1-123-ge7192d48-dirty`, the full commit and `2026-12-21T07:49:14Z` at `/api/version`, and carries the
  version and commit in `org.opencontainers.image.version` and `.revision`. Without arguments it reports
  `0.0.0-unknown`, `unknown` and the epoch, with the same values in the labels. `docker compose config` shows the
  arguments passed from the environment, and as empty strings when unset, which the Dockerfile treats as missing.

### 8. Documentation and clean-up — covers R15

- [x] `doc/DOCKER.md`: building locally passes the version arguments (commands for bash and PowerShell).
- [x] `doc/architecture.md`: a short §8 subsection *Versioning* (or in §8.9) on the scheme, `printVersion`,
  placeholders in `doc/oas.json`; §9 mentions ADR-0020.
- [x] `git grep` for `1.6.0`, `1.0.1`, `Kiar/1.0.0` and a `version` in `package.json` other than `0.0.0` finds
  no product version (A11).
- [x] Verify: the definition of done below.
- [x] Result: `doc/DOCKER.md` has the build arguments for compose (bash and PowerShell) and `docker build`, and says
  where an image reports its version. `doc/architecture.md` has §8.10 *Versioning*, a pointer from §8.7, ADR-0020
  in §9, and the stale "no backend tests" note in §8 corrected. `git grep` finds no product version: the remaining
  `1.6.0` hits are the third-party `@jridgewell/sourcemap-codec` in `package-lock.json`, and `1.0.1` only in
  per-class `@version` KDoc tags (a non-goal). `./gradlew :kiar-ingest:build` passes.

## Requirement coverage

| Requirement | Steps |
|---|---|
| R1 | 1 |
| R2 | 1 |
| R3 | 1 |
| R4 | 1, 2 |
| R5 | 1 |
| R6 | 2 |
| R7 | 3 |
| R8 | 3 |
| R9 | 4 |
| R10 | 5 |
| R11 | 6 |
| R12 | 6 |
| R13 | 2 |
| R14 | 7 |
| R15 | 8 |

## Definition of done

- [x] All steps above ticked, all acceptance criteria of the spec confirmed. A1: a scratch tag `v9.8.7` on a clean
  scratch commit made `printVersion` print `9.8.7` (step 1; tag and worktree removed afterwards). Every component
  takes the version from that same Gradle value, which the builds with `-PkiarVersion=1.2.3` (step 4) and `9.9.9`
  (step 6: manifest, `/api/version`, served `info.version`, footer, about dialog) showed end to end.
- [x] Backend builds with JDK 21: `./gradlew :kiar-ingest:build` (runs `:kiar-ingest:test`): `BuildInfoTest` 2/2,
  `ImageDeploymentTargetTest` 4 with the POSIX-only case skipped on Windows
- [x] Frontend: `npm run build` passes in `kiar-ui/`, `kiar-ui/dist` deleted afterwards. `npm test` cannot run until
  #67 is fixed (deviation, step 6); A8 was checked by hand in Chrome instead.
- [x] Routes or DTOs changed → server running on port 7070, then `./gradlew generateOAS` and `./gradlew openApiGenerate` as two separate runs; `doc/oas.json` and `kiar-ui/openapi/` fully regenerated, never edited by hand
- [x] UI text changed → keys in both `kiar-ui/src/assets/i18n/en.json` and `de.json`. `npm run i18n:check` cannot
  run until #68 is fixed (deviation, step 6); the key sets were compared directly, 303 keys each.
- [x] Invariants listed in the spec have a test that fails if they are broken (`BuildInfoTest`; the public route is checked by the step 3 request without a session, since the backend has no route test harness)
- [x] Documentation this change invalidates (agent guidelines, architecture record, review policy) is updated in this PR: architecture §8.5, §8.7, §8.10, §9; `doc/DOCKER.md`. AGENTS.md needed no change.
- [x] Spec status set to *Implemented*; ADR-0020 set to *Accepted*; this plan set to *Done*
- [x] PR body follows `.github/PULL_REQUEST_TEMPLATE.md`

Removed from the template: the *Tables changed* line, because this change touches no table.

## Deviations

| Date | Step | Deviation | Spec updated? |
|---|---|---|---|
| 2026-12-20 | 4 | Added on review: `openApiGenerate` runs with `snapshot` = `false`, so the generated client's `package.json` and `README.md` say `0.0.0` instead of `0.0.0-SNAPSHOT.<timestamp>`, and regenerating an unchanged contract no longer changes the client. | No (build detail) |
| 2026-12-20 | 6 | No frontend spec: `npm test` cannot run because Karma is not installed (#67). The warn decision is a pure function (`isVersionMismatch`) so that a spec can be added once #67 is fixed; A8 is checked by hand in the running dashboard. | No |
| 2026-12-20 | 6 | `npm run i18n:check` cannot run because its script was never committed (#68). The key sets of `en.json` and `de.json` were compared directly instead: 303 keys each, none missing. | No |
| 2026-12-21 | 7 | The build arguments are named `KIAR_BUILD_VERSION`, `KIAR_BUILD_COMMIT` and `KIAR_BUILD_COMMITTED_AT` instead of `KIAR_VERSION`, `KIAR_COMMIT` and `KIAR_COMMITTED_AT`, because `KIAR_VERSION` already selects the published image tag in compose and `.env`. | Yes (§4 Docker) |
| 2026-12-21 | 7 | `-PkiarCommittedAt` is converted to a UTC instant like the derived value. Passed straight from `git log --format=%cI`, it kept its offset (`+01:00`) and the image reported another format than a local build. An override that isn't a valid date now fails the build. | No (R4 unchanged) |
