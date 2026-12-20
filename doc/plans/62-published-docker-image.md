# Plan: Published Docker image that runs as the owner of the mapped host folders

| | |
|---|---|
| **Issue** | #62 |
| **Spec** | `doc/specs/62-published-docker-image.md` |
| **Status** | Done |
| **Author / date** | Ralph Gasser, 2026-12-19 |

## Approach

The work starts with the image and the entrypoint, because whether an arbitrary UID can run the image at all (R1, R2)
is the main risk. A smoke-test script proves it early against real containers. Named Docker volumes, prepared with a
chosen owner, stand in for host folders, so the same test runs on Linux, on Docker Desktop and later in #61's
workflow. Next comes the job-start check in `ImageDeployment`, the only backend change. It is extracted into a small
function so that it can be unit-tested without a database. The backend has no test sources yet, so this step adds the
JUnit setup. Compose, `.env.example` and the documentation follow last, once the behaviour they describe exists.

The plan was written at the user's request on 2026-12-19, before the spec's status was *Reviewed*. The review was
recorded the same day, before implementation started.

## Steps

### 1. Runtime user set at start, not at build — covers R1, R2, R3, R4, R7, R11

- [x] `Dockerfile` runtime stage:
  - remove `ARG KIAR_UID/KIAR_GID`;
  - create the default user `kiar` as 1000:1000. Keep removing the stock `ubuntu` user, and don't create a home
    directory;
  - make `/opt/kiar` world-readable and the entrypoint world-executable;
  - keep `/config` and `/data/*` owned by 1000:1000;
  - set `ENV HOME=/tmp`;
  - set `USER 1000:1000` (numeric).
- [x] `docker-compose.yml`: remove the `build.args` UID/GID. The `build:` section stays until step 4.
- [x] Test: new `docker/smoke-test.sh` (bash, needs Docker). It builds or takes an image name and runs these cases on
  named volumes whose owner is set by a helper container (`chown`):
  - `--user 1234:1234` on empty volumes: config, database and log are created, the container becomes healthy, and
    every created file belongs to 1234:1234 (A1);
  - no `--user`: `docker inspect` shows `1000:1000`, and the container starts (A3);
  - volumes created by the previous image (owner 1000) start under the new image with the default user (A11).
- [x] Verify: `docker build -t kiar-ingest:62 . && docker/smoke-test.sh kiar-ingest:62`

### 2. Start-up check that the folders are writable — covers R5, R7

- [x] `docker/entrypoint.sh`:
  - a `check_writable <folder>` function: `mkdir -p`, a probe file written and removed, and on failure the message
    from the spec's design outline (folder and `id -u`:`id -g`) followed by `exit 1`;
  - applied to the config folder (before `config.json` is generated), the database folder, the ingest folder and
    the log folder;
  - the existing `mkdir -p` calls fold into it. Nothing changes ownership or permissions.
- [x] Test: `docker/smoke-test.sh` extended with one case per folder (`/config`, `/data/db`, `/data/ingest`,
  `/data/logs`), each with a volume owned by root. The container exits non-zero, the log names the folder and
  `1234:1234`, and the JVM didn't start (no "Starting KIAR Ingest" line) (A5).
- [x] Verify: `docker/smoke-test.sh kiar-ingest:62`

### 3. Job start checks that deployment targets are writable — covers R6

- [x] `ImageDeployment.kt`: extract the per-deployment check (exists, and new: `Files.isWritable`) into a small
  internal function. It throws `IllegalArgumentException` with a message naming the deployment and its path. The
  check runs for test runs too, before `if (!context.test)`.
  `IngesterServer.scheduleJob` already turns an exception from `toFlow` into a SEVERE job log and `FAILED` before any
  document (`IngesterServer.kt:176-233`), so nothing else changes.
- [x] Test setup: `kiar-ingest/build.gradle.kts` gets `testImplementation` JUnit 5 (`junitVersion` already exists in
  `gradle.properties`) and the platform launcher. The root build already sets `useJUnitPlatform()`.
- [x] Test: `ImageDeploymentTargetTest`:
  - a missing folder is rejected;
  - a writable temporary folder is accepted;
  - a non-writable folder is rejected with the deployment's name and path in the message. This case uses POSIX
    permissions and is skipped with `assumeTrue` where the file system ignores them (Windows) (A7).
- [x] Test: `docker/smoke-test.sh` case: a job against a read-only media mount fails before the first document. This
  needs a Solr and a job template, so it is a manual check recorded in the PR (A6). It is carried out with the end-to-end check in step 6.
- [x] Verify: `./gradlew :kiar-ingest:test --tests '*ImageDeploymentTargetTest*'` (Windows: 3 passed, the POSIX case skipped; Linux as UID 1000 in `eclipse-temurin:21-jdk`: 4 passed)

### 4. Compose runs the published image, the build moves to an override — covers R8, R9

- [x] `docker-compose.yml`:
  - `image: ghcr.io/pontiussoftware/kiar-ingester:${KIAR_VERSION:-latest}` and `user: "${KIAR_UID:-1000}:${KIAR_GID:-1000}"`;
  - no `build:` section;
  - commented examples for a second media target under `/data/media/<name>` and for read-only source mounts.
- [x] New `docker-compose.build.yml`, containing only `build: .` for the `kiar` service.
- [x] `.env.example`: `KIAR_UID`/`KIAR_GID` now describe the runtime user, `KIAR_VERSION` names a published tag, and
  one variable is added per extra media folder.
- [x] Verify (A8):
  - `docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build` builds as
    `ghcr.io/pontiussoftware/kiar-ingester:<KIAR_VERSION>` and starts;
  - after `docker compose down`, `docker compose up -d` starts that image without building;
  - `docker compose config` shows `user` and no `build`.

### 5. Operator documentation — covers R10, R9

- [x] `doc/DOCKER.md` rewritten. It covers:
  - pulling a version;
  - the folder table with read/write and read-only marked;
  - choosing the UID/GID and preparing ownership (`chown`, or an existing owner);
  - several media targets (`/data/media/<name>`, any path works, the UI uses container paths);
  - read-only source mounts;
  - the start-up error message and its fix;
  - the job error for non-writable deployment targets;
  - upgrading (back up `/data/db`, change `KIAR_VERSION`, `docker compose pull`);
  - building locally with the override file;
  - running `docker/smoke-test.sh`.
- [x] `doc/DOCKER.md` also explains named volumes. While one is still empty, Docker copies the owner of the image's
  folder onto it each time it is mounted, so with `--user` either map host folders, which is the recommended way,
  or mount the volume with `nocopy`.
- [x] `doc/architecture.md`: §8.9 gets a sentence on the start-up checks and the job-start check, and §3 (file system
  row) notes that deployment targets must be writable.
- [x] Verify: every command in `DOCKER.md` is run once, as written, against the image from step 1 (A10). Done with the local build tagged `ghcr.io/pontiussoftware/kiar-ingester:62-test`. `docker compose pull` and the
  published version tags can only be run once #61 publishes the image.

### 6. End-to-end acceptance with a job — covers R1, R6, R7, R9

- [x] With the compose setup from step 4 under `KIAR_UID=1234`, against a test Solr:
  - run a job with two image deployments pointing at two mapped media folders;
  - check that both receive images owned by 1234:1234 (A2, A9);
  - check that a read-only source mount is read and unchanged (A9);
  - check that the job against a read-only deployment target fails first (A6).
- [x] Record the results in the PR. Run on 2026-12-19 with `solr:9` (core `objects`) and the local build
  `ghcr.io/pontiussoftware/kiar-ingester:62-test`, started with `docker run --user 1234:1234` on named volumes
  (`nocopy`) prepared as in `doc/DOCKER.md`, instead of compose:
  - A2, A9: a JSON job with two objects reached INGESTED (2 processed, 0 skipped, 0 errors). The deployments `web`
    (`/data/media/web`) and `archive` (`/data/media/archive`) each received both images, owned by 1234:1234. Nothing
    on the writable volumes belonged to another owner. Solr held both documents with paths for both targets.
  - A9: the source images on the read-only mount `/mnt/kimmedia` were read and left unchanged (owner and times from
    before the job).
  - A6: after a third deployment to `/data/media/readonly` (mounted `:ro`) was added, the next job was FAILED with
    0 documents processed and the log entry `Directory /data/media/readonly of image deployment 'readonly' is not
    writable`. Solr still held the 2 documents.

## Requirement coverage

| Requirement | Steps |
|---|---|
| R1 | 1, 6 |
| R2 | 1 |
| R3 | 1 |
| R4 | 1 |
| R5 | 2 |
| R6 | 3, 6 |
| R7 | 1, 2, 6 |
| R8 | 4 |
| R9 | 4, 5, 6 |
| R10 | 5 |
| R11 | 1 |

## Definition of done

- [x] All steps above ticked, all acceptance criteria of the spec confirmed
- [x] Backend builds with JDK 21: `./gradlew :kiar-ingest:build` (runs `:kiar-ingest:test` where tests exist). BUILD SUCCESSFUL, `ImageDeploymentTargetTest` 4 tests (1 skipped on Windows, all 4 pass on Linux)
- [x] Frontend: does not apply, no change in `kiar-ui/` (the image build still compiles it, step 1)
- [x] Routes or DTOs changed: does not apply, no API change
- [x] Tables changed: does not apply, no schema change (existing databases are covered by A11)
- [x] UI text changed: does not apply, no UI change
- [x] Invariants listed in the spec have a test that fails if they are broken: the definition of done is the only
  invariant touched; R6 has `ImageDeploymentTargetTest`, and the container behaviour has `docker/smoke-test.sh`
- [x] Documentation this change invalidates (`doc/DOCKER.md`, `doc/architecture.md`, `.env.example`) is updated in
  this PR
- [x] Spec status set to *Implemented*; ADR-0019 set to *Accepted*; this plan set to *Done*
- [x] PR body follows `.github/PULL_REQUEST_TEMPLATE.md`

## Deviations

| Date | Step | Deviation | Spec updated? |
|---|---|---|---|
| 2026-12-19 | 1 | `smoke-test.sh` mounts its named volumes with `nocopy`. Without it, Docker copies the owner of the image's (empty) folder onto an empty volume at every mount, which undid the test's chown. This also affects operators who use named volumes with `--user`, so step 5 gained a bullet to document it. | No |
| 2026-12-19 | 2 | `/config` is checked only when `config.json` has to be generated, not at every start. KIAR never writes to `/config`, and checking it always would reject a configuration mapped read-only, which works today. `smoke-test.sh` covers both cases. | Yes: R5 and A5 |
| 2026-12-19 | 6 | The end-to-end run used `docker run --user 1234:1234` with named volumes instead of compose with `KIAR_UID=1234`. On Docker Desktop, host folders don't keep Linux owners, so ownership could only be checked on volumes. Compose itself was checked in step 4. The run also showed a doubled period in the job log, so the messages of `checkDeploymentTarget` no longer end with one. | No |
