# Published Docker image that runs as the owner of the mapped host folders

| | |
|---|---|
| **Issue** | #62 |
| **Status** | Draft |
| **Branch** | `feature/62-published-docker-image` |
| **Plan** | `doc/plans/62-published-docker-image.md` |
| **Decisions** | [ADR-0019](../decisions/0019-container-user-set-at-runtime.md) (Proposed) |
| **Author / date** | Ralph Gasser, 2026-12-19 |

## 1. Context

KIAR Ingester is deployed as one container ([ADR-0003](../decisions/0003-ship-one-deployable.md)). The container
relies heavily on folders provided by the host. Today the image is only built locally (`docker compose up -d --build`,
`doc/DOCKER.md`). #61 will publish it on GHCR, and then the operator no longer builds the image. Whatever this
change sets at build time is the same for everyone who pulls it.

**Current state, verified:**

- **The owner is fixed at build time.** `Dockerfile`:
  - the build arguments `KIAR_UID` / `KIAR_GID` (default 1000) create the user `kiar` with a home directory;
  - the image removes the stock `ubuntu` user so that UID 1000 is free;
  - it creates `/config` and `/data/{db,ingest,logs,media}`, gives them to `kiar`, and declares them as `VOLUME`s;
  - it runs as `USER kiar`.

  `docker-compose.yml` passes `KIAR_UID`/`KIAR_GID` as build arguments, and `.env.example` documents them. A
  published image therefore always runs as UID 1000.
- **Start-up.** `docker/entrypoint.sh`:
  - it generates `config.json` from `KIAR_*` variables when there is none (it needs `/config` to be writable);
  - it creates the database, ingest and log folders named in the configuration (`mkdir -p`);
  - it starts the JVM with `-cp "/opt/kiar/lib/*"`.

  It doesn't check whether the folders are writable. A folder the container can't write fails later:
  - SQLite at the first write, since it also needs to create its journal file next to `kiar.db`;
  - Log4j at start-up (`Application.kt:94` sets `log4j.saveDirectory`);
  - an upload or a harvest at `Files.createDirectories(ingestPath)` (`api/routes/job/Harvest.kt:62`).
- **Image deployment targets are not fixed paths.** Each image deployment carries its own `path`, edited in the UI and
  stored in SQLite ([ADR-0006](../decisions/0006-configuration-as-data.md)). The writers are:
  - jobs: `<path>/<participant>/<name>` and `<path>/<participant>/<name>~tmp`
    (`ingester/processors/transformers/ImageDeployment.kt:55-65`);
  - institution images: `<path>/institutions/<name>/…` (`api/routes/institution/Institution.kt:435-445`);
  - collection images: `<path>/collections/<name>/…` (`api/routes/collection/Collection.kt:414`).

  A job checks only that `path` exists (`ImageDeployment.kt:57-59`), not that it is writable. So a deployment
  pointing at a read-only or foreign-owned mount fails image by image in the middle of a job. Several deployments
  can already point at several mapped host folders; `/data/media` is only the documented default.
- **Source images are read** from wherever the metadata points (the image value parser). They are mapped read-only
  under the same path, for example `/mnt/kimmedia:/mnt/kimmedia:ro` (`docker-compose.yml`, `doc/DOCKER.md`).
- **Other files the JVM writes:**
  - temporary files in `java.io.tmpdir` (`utilities/extensions/CallExtensions.kt:197`,
    `utilities/SafeImageLoader.kt:60`);
  - no code reads `user.home`.

  Under `--user` with a UID that has no entry in `/etc/passwd`, `HOME` is `/`, which isn't writable.
- **Health check:** `curl` to the dashboard. It doesn't depend on the user.

## 2. Goals and non-goals

**Goals**

- The image published by #61 runs under any UID/GID the operator passes at runtime (`docker run --user`, compose
  `user:`). Files it creates on mapped host folders belong to that UID/GID.
- A misconfigured folder is reported at once, by name, instead of failing in the middle of a job.
- The operator runs the published image without the source tree, and maps as many media targets as they need.
- `doc/DOCKER.md` is the complete operator manual for the published image.

**Non-goals** (from #62)

- Publishing the image (#61) and the version labels (#60).
- Starting as root and switching to a `PUID`/`PGID` user with `gosu` (rejected, [ADR-0019](../decisions/0019-container-user-set-at-runtime.md)).
- Kubernetes or Helm manifests.
- Running Solr in the same compose file.

## 3. Requirements

| # | Requirement |
|---|---|
| R1 | The image runs correctly under any numeric UID/GID passed at runtime, including one without an `/etc/passwd` entry. Everything the application needs from the image (`/opt/kiar`, the entrypoint) is readable and executable by any user. |
| R2 | The process has a writable home and a writable temporary folder under any UID (for example `HOME=/tmp`), independent of the mapped folders. |
| R3 | Without `--user` the image runs as a non-root default user (UID/GID see *Decisions needed*). It never runs as root. |
| R4 | Ownership is no longer a build parameter: the `KIAR_UID`/`KIAR_GID` build arguments are removed from `Dockerfile`, `docker-compose.yml` and `.env.example`. |
| R5 | At start-up the entrypoint checks that `/config` (or the folder of `$KIAR_CONFIG`), the database folder, the ingest folder and the log folder exist or can be created, and are writable. If one isn't, the container exits with a non-zero code before the JVM starts. The message names the folder and the UID:GID the container runs as. |
| R6 | When a job starts, every image deployment target is checked for writability, together with the existing check that it exists (`ImageDeployment.kt`). A non-writable target fails the job before the first document, with a log entry naming the deployment and its path. A test run checks too, but writes nothing. |
| R7 | Files and folders the container creates on mapped host folders belong to the runtime UID/GID. The container never changes the ownership or permissions of host folders. |
| R8 | `docker-compose.yml` runs the published image `ghcr.io/pontiussoftware/kiar-ingester:${KIAR_VERSION}` as `user: "${KIAR_UID}:${KIAR_GID}"`, with no `build:` section. A separate compose override file builds the image locally from source under the same name. |
| R9 | The compose file and `.env.example` show how to map more than one image deployment target and more than one read-only source mount. |
| R10 | `doc/DOCKER.md` covers: pulling a version; the folder table (read/write vs read-only); choosing and passing the UID/GID; preparing host folder ownership; several media targets and their container paths in the UI; read-only source mounts; the start-up error messages and their fixes; upgrading (back up `/data/db`, change `KIAR_VERSION`); building locally. |
| R11 | Existing installations keep working. Host folders owned by UID 1000 with the documented `.env` (`KIAR_UID=1000`) need no change of ownership, and `config.json`, the database and the logs are taken over unchanged. |

## 4. Design outline

Only deployment files change, plus one check in the ingest pipeline. There's no API, schema or UI change.

- **`Dockerfile` (runtime stage):**
  - drop `ARG KIAR_UID/KIAR_GID`;
  - create a fixed default user (with no shell and no need for a home directory);
  - make `/opt/kiar` world-readable and `entrypoint.sh` world-executable;
  - keep `/config` and `/data/*` as mount points owned by the default user (they're only used when nothing is mapped);
  - set `ENV HOME=/tmp` (`/tmp` is world-writable with the sticky bit in the Temurin base image);
  - `USER <default uid>:<default gid>`, numeric, so the non-root check of orchestrators works.
- **`docker/entrypoint.sh`:**
  - after generating `config.json` and reading the paths, a `check_writable` function for each folder:
    `mkdir -p`, then a write test (create and remove a probe file);
  - on failure it prints `KIAR cannot write to <folder> (running as UID:GID <id -u>:<id -g>). Make the host folder writable for this user or pass --user …`
    and exits 1;
  - writing `config.json` to an unwritable `/config` gives the same message.
- **`ImageDeployment.kt`:** next to `Files.exists(deployTo)`, add `Files.isWritable(deployTo)`. It fails the job the way a
  missing folder does today, so the job outcome follows [ADR-0013](../decisions/0013-job-outcome-semantics.md) (a
  fundamental problem, so the job is FAILED). `Files.isWritable` honours read-only mounts and file permissions.
- **`docker-compose.yml`:**
  - `image: ghcr.io/pontiussoftware/kiar-ingester:${KIAR_VERSION:-latest}` and `user: "${KIAR_UID:-1000}:${KIAR_GID:-1000}"`;
  - commented examples for a second media target (`/data/media/<name>` or another path) and for read-only source mounts.
- **New `docker-compose.build.yml`:** adds `build: .` for `docker compose -f docker-compose.yml -f docker-compose.build.yml up --build`.
- **`.env.example`:** `KIAR_UID`/`KIAR_GID` stay, now meaning the runtime user. Comments are updated.
- **`doc/DOCKER.md`:** rewritten for the published image (R10). `doc/architecture.md` §7 still points to DOCKER.md, and §8
  gets a line on start-up folder checks if a fitting subsection exists.

**Invariants touched**

- Never edit `doc/oas.json` or `kiar-ui/openapi/` by hand: not touched, since there's no API change.
- `Schema.kt` only creates missing tables: not touched.
- Definition of done (`doc/plans/template.md`): applies. The backend change in `ImageDeployment.kt` needs a test.

## 5. Acceptance criteria

| # | Criterion | Proves |
|---|---|---|
| A1 | With host folders owned by `1234:1234` (none of them existing yet below the mapped roots), `docker run --user 1234:1234` starts, generates `config.json`, creates the database and `kiar.log`, and the dashboard reports healthy. | R1, R2, R7 |
| A2 | Under `--user 1234:1234`, an ingest job with an image deployment to a mapped media folder completes and writes images. Every file and folder created on the host (config, database, logs, ingest, media) belongs to `1234:1234`. | R1, R2, R7 |
| A3 | Without `--user`, `docker inspect` shows a numeric non-root `User`, and the container runs as that UID with folders owned by it. | R3 |
| A4 | `Dockerfile`, `docker-compose.yml` and `.env.example` contain no build argument for UID/GID. | R4 |
| A5 | With `/data/db` mapped to a folder the runtime user can't write, the container exits non-zero within seconds, without starting the JVM. The log names `/data/db` and the UID:GID. The same holds for `/config`, `/data/ingest` and `/data/logs`. | R5 |
| A6 | A job whose image deployment points at a read-only mount fails before the first document, with a log entry naming the deployment and the path. Nothing is written to Solr. | R6 |
| A7 | A unit test covers the non-writable deployment target in `ImageDeployment`. | R6 |
| A8 | `docker compose up -d` with `.env` from `.env.example` pulls `ghcr.io/pontiussoftware/kiar-ingester` and starts without a local build. `docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build` builds from source and starts. | R8 |
| A9 | Two image deployments pointing at two mapped host folders, as shown in the compose example, each receive their images. A read-only source mount is read, and nothing is written there. | R9, R6 |
| A10 | `doc/DOCKER.md` covers every topic listed in R10, and the commands it shows work as written. | R10 |
| A11 | A data folder produced by the current image (UID 1000, built with the old build arguments) runs under the new image with the default `.env`, with no change of ownership. Users, configuration and job history are intact. | R11 |

## 6. Decisions needed

- [x] **How the container user matches the host folders.** Decided: at runtime with `--user` / `user:`. No root start
  and no `PUID`/`PGID`. → [ADR-0019](../decisions/0019-container-user-set-at-runtime.md) (Proposed)
- [ ] **The default UID/GID of the image.** Options:
  - **1000:1000.** Matches every existing installation (R11) and the usual first user on a Linux host.
  - **10001:10001.** Avoids overlapping with real host users, a common hardening recommendation.

  Recommendation: **1000:1000**. Compose and `.env.example` pass the user explicitly anyway, so the default only
  matters for a bare `docker run`, and keeping it avoids breaking existing hosts. Recorded in ADR-0019 once answered.
- [ ] **The layout of media targets.** Options:
  - one root `/data/media` with a sub-folder per target (`/data/media/<name>`, each mapped separately);
  - free container paths per target.

  Both already work, since the path is free text in the UI. Recommendation: **document `/data/media/<name>` as the
  convention**, and mention that any path works. This is a convention only, so no ADR is needed.

## 7. Open questions

1. **Order relative to #61.** A8 pulls the published image, which exists only once #61 is done. Should A8 be checked
   after #61 is merged? Proposed: yes, and until then A8 is checked by tagging a local build as
   `ghcr.io/pontiussoftware/kiar-ingester:<tag>`.
2. **R6 adds a backend check** (writability of deployment targets at job start). The issue asks for early failure but
   names only the entrypoint. Is the check in `ImageDeployment` in scope?
3. **Default UID:** 1000 (recommended) or 10001?

## 8. Review log

| Date | Reviewer | Outcome |
|---|---|---|
| | | |
