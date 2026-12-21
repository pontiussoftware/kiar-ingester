# Running KIAR Ingest with Docker

The image `ghcr.io/pontiussoftware/kiar-ingester` contains the Kotlin backend and the Angular dashboard in one process.
Everything the application writes lives below `/config` and `/data` inside the container. You map host folders onto
those paths, and the container works with them as the user you start it with.

## Quick start

```bash
cp .env.example .env          # set KIAR_VERSION, KIAR_UID/KIAR_GID and the host folders
docker compose up -d
```

The dashboard is then available at `http://localhost:7070`, or at the port set in `KIAR_PORT`.

On the first start the container generates `config.json` in the mapped config folder from the `KIAR_*` environment
variables. After that, the file is the single source of truth: edit it and restart the container to change settings. A
ready-made example is in `configurations/docker-config.json`.

## Versions

Every release `vX.Y.Z` publishes the image for `linux/amd64` with the tag `X.Y.Z`. The moving tags `X.Y`, `X` and
`latest` point to the highest release in their scope, so a patch for an older line never takes over `latest`. How
releases are cut is described in [RELEASING.md](RELEASING.md). Pin an exact version in production by setting
`KIAR_VERSION` in `.env`:

```bash
KIAR_VERSION=1.6.0
```

`latest` always points to the newest release. The release notes, the distribution archives and the OpenAPI document
of each version are on the [releases page](https://github.com/pontiussoftware/kiar-ingester/releases).

Every image reports the version it was built as: in the dashboard footer, at `GET /api/version` and in the image
labels `org.opencontainers.image.version` and `org.opencontainers.image.revision`
(`docker inspect --format '{{json .Config.Labels}}' <image>`).

## Folders

| Container path | Purpose | Access | `.env` variable |
|---|---|---|---|
| `/config` | `config.json`. KIAR only reads it; it is written once, when it is missing. | read/write on the first start, read-only after that if you like | `KIAR_CONFIG_DIR` |
| `/data/db` | SQLite database (`kiar.db` and its journal) | read/write | `KIAR_DB_DIR` |
| `/data/ingest` | Uploaded KIAR files and watched job template sources, one sub-folder per participant | read/write | `KIAR_INGEST_DIR` |
| `/data/logs` | Application log (`kiar.log`, rolled at 100 MB) | read/write | `KIAR_LOG_DIR` |
| `/data/media` | Default target for image deployments | read/write | `KIAR_MEDIA_DIR` |
| `/data/media/<name>` | Further image deployment targets, one per mapping | read/write | e.g. `KIAR_MEDIA_WEB_DIR` |
| any path, e.g. `/mnt/kimmedia` | Source images referenced by the metadata | read-only (`:ro`) | e.g. `KIAR_SOURCE_DIR` |

The dashboard stores some settings that refer to **container paths**, not host paths:

- **Image deployments** (Apache Solr configuration, section "Image Deployments"): the target folder of each deployment.
  Use `/data/media` for a single target. For several targets, for example one per web server, map one host folder per
  target to `/data/media/<name>` and enter that path in the deployment. In that case, remove the `/data/media` mapping
  itself, so that Docker does not create the mount points inside a host folder. Any other container path works too,
  but the convention keeps the deployments easy to read.
- **Image sources**: the image value parser resolves the paths found in the metadata, optionally rewritten by the
  mapping's search/replace parameters. Map the host share read-only under exactly the path the mapping produces, for
  example `- /mnt/kimmedia:/mnt/kimmedia:ro`.

`docker-compose.yml` and `.env.example` contain commented examples for both.

## User and permissions

The container runs as the user you give it. It doesn't change the ownership or permissions of a mapped folder. Every
file it creates belongs to that user. Choose the UID/GID of the user that owns the host folders, typically the account
the web server or the operator uses, and set it in `.env`:

```bash
KIAR_UID=$(id -u kiar)        # or any numeric UID/GID; the user needs no account inside the image
KIAR_GID=$(id -g kiar)
```

With `docker run`, pass it as `--user UID:GID`. Without it, the image runs as `1000:1000`. It never runs as root.

Prepare the host folders once, before the first start:

```bash
sudo mkdir -p /srv/kiar/{config,db,ingest,logs,media}
sudo chown -R 1234:1234 /srv/kiar
```

Folders that already belong to the chosen user need no change. Installations created with earlier images belong to
`1000:1000` and keep working with the defaults.

**Start-up check.** Before the server starts, the container checks that it can write to the database, ingest and log
folders, and to the config folder when it has to create `config.json`. If one is not writable, the container stops at
once with exit code 1:

```
KIAR cannot write to /data/db (running as UID:GID 1234:1234).
Make the host folder mapped to /data/db writable for this user, or start the container with --user set to its owner.
```

Fix the ownership of that host folder (`chown`), or start the container as its owner.

**Image deployment targets** are only known from the configuration in the dashboard, so they are checked when a job
starts. A job whose target folder is missing or not writable fails before its first document, with a job log entry
such as `Directory /data/media/web of image deployment 'preview' is not writable`

**Named volumes** behave differently from host folders. While a named volume is empty, Docker gives it the owner of the
image's folder (`1000:1000`) each time it is mounted. With another `--user`, map host folders (recommended), or mount
the volume with `nocopy` and give it the right owner once, e.g.
`docker run --rm --user 0:0 --entrypoint chown -v kiar-db:/data/db:nocopy ghcr.io/pontiussoftware/kiar-ingester:1.6.0 1234:1234 /data/db`.

## Running without compose

```bash
docker run -d --name kiar-ingest -p 7070:7070 --user 1234:1234 \
  -v /srv/kiar/config:/config -v /srv/kiar/db:/data/db -v /srv/kiar/ingest:/data/ingest \
  -v /srv/kiar/logs:/data/logs -v /srv/kiar/media:/data/media \
  -v /mnt/kimmedia:/mnt/kimmedia:ro \
  ghcr.io/pontiussoftware/kiar-ingester:1.6.0
```

## Upgrading

1. Back up the database folder (`/data/db` on the host), with the container stopped or using `sqlite3 kiar.db ".backup …"`.
2. Set `KIAR_VERSION` in `.env` to the new version.
3. Run `docker compose pull && docker compose up -d`.

Read the release notes of every version you skip first. Missing tables are created at start-up. Changes to existing
tables need a manual migration, which is described in the pull request that made the change; the release notes link
each pull request.

## Memory

`JAVA_OPTS` is passed straight to the JVM. The default `-XX:MaxRAMPercentage=75.0` sizes the heap relative to the
container's memory limit, which you can set with `deploy.resources.limits.memory`. Use explicit values such as
`-Xms512m -Xmx4g` if you prefer fixed sizes.

## Health check

The image declares a `HEALTHCHECK` that requests the dashboard index page every 30 seconds. `docker ps` shows the
container as `healthy` once the server accepts connections.

## Building the image locally

```bash
docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build
```

This builds the image from the source tree under the published name and `KIAR_VERSION`. A later `docker compose up -d`
then runs that build until an image of that version is pulled.

The build context doesn't include `.git`, so the image can't work out its own version (ADR-0020). Pass it in from the
checkout, or the image reports `0.0.0-unknown`:

```bash
export KIAR_BUILD_VERSION=$(./gradlew -q printVersion)
export KIAR_BUILD_COMMIT=$(git rev-parse HEAD)
export KIAR_BUILD_COMMITTED_AT=$(git log -1 --format=%cI)
docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build
```

In PowerShell:

```powershell
$env:KIAR_BUILD_VERSION = ./gradlew -q printVersion
$env:KIAR_BUILD_COMMIT = git rev-parse HEAD
$env:KIAR_BUILD_COMMITTED_AT = git log -1 --format=%cI
docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build
```

Without compose, pass the same values as build arguments:

```bash
docker build -t kiar-ingest:dev \
  --build-arg KIAR_BUILD_VERSION="$(./gradlew -q printVersion)" \
  --build-arg KIAR_BUILD_COMMIT="$(git rev-parse HEAD)" \
  --build-arg KIAR_BUILD_COMMITTED_AT="$(git log -1 --format=%cI)" .
```

The build stage uses the Gradle wrapper and downloads its own Node.js, so only Docker is required on the build machine.
Gradle's cache is kept in a BuildKit cache mount, which makes rebuilds after source changes considerably faster. Don't
run two builds at the same time: they share that cache and fail on its lock.

## Smoke test

`docker/smoke-test.sh` checks an image against the behaviour described above. It uses throwaway named volumes and
needs only Docker and bash:

```bash
docker/smoke-test.sh kiar-ingest:dev                    # runtime user, default user, start-up checks
docker/smoke-test.sh kiar-ingest:dev <older image>      # also: data created by the older image keeps working
```

## First administrator

A fresh database contains no users. Create the first administrator directly in the SQLite database in the mapped `db`
folder (the password is stored as a BCrypt hash), then log in and manage further users through the dashboard.
