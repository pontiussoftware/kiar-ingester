# KIAR Ingester — Architecture record

The current architecture of KIAR Ingester in one place, structured after [arc42](https://arc42.org) but kept
to the sections that pay off. It explains *what* the system is and *why* it is built the way it is; every
decision it states has its rationale in [decisions/](decisions/README.md).

**Conventions:** every section opens with a one-paragraph summary; statements about the code name the file
that proves them; omitted sections are listed at the end with the reason. Kotlin paths are relative to
`kiar-ingest/src/main/kotlin/ch/pontius/kiar/` unless they start with a module or folder name.

**Maintenance.** Update this document in the same pull request as the change that invalidates it.

## 1. Introduction and goals

KIAR Ingester (the "KIAR Dashboard") collects object metadata and images from museums and other heritage
institutions, normalises them into Apache Solr documents, deploys preview images, and publishes them to the configured
Apache Solr instance. In addition, it can provide results through OAI-PMH and SRU. Participants deliver exports as files, 
either uploaded through the dashboard or dropped into a watched folder. Administrators configure how each export is mapped. 
Managers and viewers follow their institutions' jobs.

### 1.1 Requirements overview

| Capability | Where in code |
|---|---|
| Accept exports as XML, JSON, Excel or KIAR (ZIP of XML/JSON entries plus resources) files, by chunked upload or by a watched file | `api/routes/job/Harvest.kt`, `ingester/watcher/FileWatcher.kt`, `ingester/processors/sources/` |
| Map source attributes to Solr fields with configurable entity/attribute mappings and typed value parsers | `api/model/config/mappings/`, `ingester/parsing/` |
| Enrich, validate and ingest documents into one or more Solr collections, filtered per institution, per object and by selector | `ingester/processors/transformers/`, `ingester/processors/sinks/ApacheSolrSink.kt` |
| Deploy resized preview images (JPEG/PNG) to configured folders | `ingester/processors/transformers/ImageDeployment.kt` |
| Maintain institutions and thematic collections (master data, images, geocoding) and publish them to dedicated Solr collections | `api/routes/institution/`, `api/routes/collection/` |
| Republish object collections via OAI-PMH (Dublin Core, EDM, raw Solr) and SRU | `servers/oai/OaiServer.kt`, `servers/mapper/`, `servers/sru/SruServer.kt` |
| Role-based dashboard for administrators, managers and viewers | `kiar-ui/`, `api/routes/RoleAuthorization.kt` |

### 1.2 Quality goals

Inferred from the code and its comments; to be confirmed by the project lead.

| Priority | Goal | Meaning |
|---|---|---|
| 1 | Data integrity of published collections | A failed ingest never leaves a participant's data purged or half-committed in Solr (§8.3). |
| 2 | Transparent outcomes | Every document's fate (ingested, ingested with warnings, rejected) is visible in counters and job logs (§8.4). |
| 3 | Security | Public endpoints and file/URL handling can't be used for injection, SSRF, XXE or access beyond a user's institution (§8.5). |
| 4 | Operability | One process, one config file, one SQLite file; runs as a Docker container with mapped folders ([DOCKER.md](DOCKER.md)). |

### 1.3 Stakeholders

| Stakeholder | Interest |
|---|---|
| Administrators (`Role.ADMINISTRATOR`) | Configure Solr instances, mappings, job templates, institutions, collections and users. |
| Managers (`Role.MANAGER`) | Upload exports and run or abort jobs for their own institution's participant, and maintain their institution's data and images. |
| Viewers (`Role.VIEWER`) | See the job dashboard, read-only: no job logs and no job actions. |
| Harvesters and portals | Consume OAI-PMH and SRU, and the Solr collections directly. |
| Operators | Run the container, map the data folders, keep Solr reachable. |

## 2. Constraints

| Constraint | Consequence |
|---|---|
| JVM 21, Kotlin 2.5 (`build.gradle.kts`) | Builds need JDK 21; newer JDKs fail on the JVM target. |
| Apache Solr is the publication store, with schemas owned outside this project | Field validation is derived at runtime from each collection's Solr schema (§8.3), and field names follow the Solr schema's German names (`ingester/solrj/Field.kt`). |
| SQLite as the only local store, opened with `foreign_keys=on` and serialisable isolation (`Application.kt`) | Single-node deployment, and no concurrent writers outside this process. |
| Standard protocols for publication: OAI-PMH 2.0, Dublin Core, Europeana EDM, SRU | Mappers must stay schema-conformant (`servers/mapper/Formats.kt`). |
| Exports come from third-party collection management systems (e.g. museumPlus, culture.web) | Mappings are data, configured in the UI, not code. Image sources may be files, URLs or the museumPlus API. |
| The Angular API client is generated from the backend's OpenAPI document | `doc/oas.json` and `kiar-ui/openapi/` are generated artifacts, regenerated as a whole and never edited by hand. |

## 3. Context and scope

```
   Participants / CMS exports                 Administrators, managers, viewers
     │ (upload)      │ (drop file)                        │ HTTPS (browser)
     ▼               ▼                                    ▼
 ┌────────────────────────────────────────────────────────────────┐
 │                       KIAR Ingester (one JVM)                  │
 │  kiar-ui SPA ── /api (Ktor) ── IngesterServer ── OAI/SRU servers │
 │                    │ SQLite (config, jobs, logs, users)          │
 └──────┬──────────────────┬──────────────────┬───────────────────┘
        │ SolrJ (HTTP)     │ files            │ HTTP
        ▼                  ▼                  ▼
  Apache Solr       ingest folder,     image URLs / museumPlus API,
  (1..n configs)    image deployments  Nominatim (geocoding)
        ▲
        │ OAI-PMH / SRU  ◄── harvesters, portals
```

| Neighbour | Interface | Where in code |
|---|---|---|
| Browser (dashboard) | SPA served from the classpath (`html/browser`) plus a JSON API under `/api`, with a session cookie | `Application.kt`, `api/routes/Routing.kt`, `kiar-ui/` |
| Apache Solr | SolrJ over HTTP: schema requests, add, delete-by-query, commit, rollback, query. Credentials are per configuration. | `solr/SolrClientProvider.kt`, `ingester/processors/sinks/`, `database/config/SolrConfigs.kt` |
| File system: ingest folder | `<ingestPath>/<participant>/<jobId>.job` (uploads) and `<ingestPath>/<participant>/<template>.<suffix>` (watched files) | `api/routes/job/Harvest.kt`, `ingester/IngesterServer.kt` |
| File system: image deployments | `<deployment.path>/<participant>/<deployment.name>/<uuid>_NNN.jpg` (`.png` for PNG deployments), plus `institutions/` and `collections/` sub-folders. The folder must exist and be writable when a job starts. | `ingester/processors/transformers/ImageDeployment.kt`, `api/routes/institution/Institution.kt`, `api/routes/collection/Collection.kt` |
| Image sources | Local files, HTTP(S) URLs, museumPlus web service | `ingester/parsing/values/images/` |
| Nominatim (OpenStreetMap) | Geocodes institution addresses when they are saved | `utilities/Geocoding.kt` |
| Harvesters, portals | Public `GET/POST /api/{collection}/oai-pmh` and `GET /api/{collection}/sru` | `api/routes/publication/` |

**Out of scope:** the Solr schemas and the portals that consume them; authoring of source data.

## 4. Solution strategy

The handful of choices that shape everything else. Their rationale is in the linked decision records.

| Choice | Consequence | Decision |
|---|---|---|
| **One deployable**: Ktor/Netty server that also hosts the Angular SPA, the ingest engine and the publication endpoints (`Application.kt`, `kiar-ingest/build.gradle.kts` depends on the `kiar-ui` `frontendFiles` artifact) | Same-origin API (CORS only for development), one process to operate, and sessions are in memory. | [ADR-0003](decisions/0003-ship-one-deployable.md) |
| **Configuration as data**: Solr instances, collections, image deployments, entity mappings, transformers and job templates live in SQLite and are edited in the UI (`database/config/`) | New sources need no code change unless a new parser, source type or transformer is required. | [ADR-0006](decisions/0006-configuration-as-data.md) |
| **Ingest as a linear Kotlin `Flow` pipeline**: Source → transformers → image deployment → sink (`api/model/job/Job.kt#toPipeline`) | Streaming, memory-bounded processing. Stages compose through `Source`/`Transformer`/`Sink` interfaces. | [ADR-0007](decisions/0007-flow-pipeline.md), [ADR-0008](decisions/0008-one-job-at-a-time.md) |
| **Purge and replace per participant**: each ingest deletes the participant's documents in every target collection, then re-adds and commits, or rolls back (`AbstractApacheSolrSink.kt`) | Simple full-refresh semantics with no delta tracking. It relies on Solr transactions (§8.3, §11). | [ADR-0009](decisions/0009-purge-and-replace-per-participant.md) |
| **Solr as the publication store**: OAI-PMH and SRU query Solr directly; there is no local copy of records | The publication endpoints reflect exactly what Solr holds. | [ADR-0011](decisions/0011-publish-from-solr.md) |
| **Generated API client**: the OpenAPI document is generated from route descriptions at runtime (`api/openapi/`) and the Angular client from it | API changes flow to the UI through regeneration, not hand edits. | [ADR-0012](decisions/0012-generated-api-client.md) |

## 5. Building block view

### Level 1: modules

| Module | Content | Depends on |
|---|---|---|
| `kiar-ingest` | Kotlin backend: API, ingest engine, publication servers, persistence | `kiar-ui` (packaged SPA as `kiar-ui.jar`, `html/` on the classpath) |
| `kiar-ui` | Angular 21 dashboard (NgModule-based, Angular Material, ngx-translate en/de), with the generated client in `kiar-ui/openapi/` | the backend's OpenAPI document (`doc/oas.json`) at build time |

### Level 2: packages of `kiar-ingest`

| Package | Responsibility |
|---|---|
| `Application.kt` | Entry point: loads `config.json`, connects SQLite, creates the schema if tables are missing, and installs the Ktor plugins (sessions, security headers, CORS, status pages), OpenAPI/Swagger and the SPA. |
| `config` | `Config`: paths (db, ingest, logs), port, retention, cookie and CORS settings. |
| `api.routes` | Route tree (`Routing.kt`), role guard (`RoleAuthorization.kt`) and one file per resource: session, user, institution, collection, job, config (Solr, mappings, templates, participants), master data, and publication (OAI, SRU). |
| `api.model` | Serializable API DTOs, which double as domain model (e.g. `Job.toPipeline`, `AttributeMapping.newParser`, `TransformerConfig.newInstance`). |
| `api.openapi` | OpenAPI DSL for route descriptions, plus schema inference that keeps the document compatible with the generator. |
| `database` | Exposed table objects grouped by area (`config`, `institutions`, `jobs`, `collections`, `publication`), and `Schema.kt`. |
| `ingester` | `IngesterServer` (job scheduling, file watchers, periodic tasks), `processors` (sources, transformers, sinks, `ProcessingContext`), `parsing` (XML/JSON document parsers, value parsers), `solrj` (field catalogue, document helpers), `media` and `watcher`. |
| `kiar` | Reader for the KIAR archive format (ZIP with XML/JSON metadata entries and resources). |
| `servers` | `oai` (OAI-PMH verbs, resumption tokens), `sru`, `mapper` (Solr document → DC / EDM / Solr XML). |
| `solr` | `SolrClientProvider`: creates SolrJ clients per configuration. |
| `tasks` | Daily timer tasks: purge old job logs, remove obsolete input files. |
| `utilities` | Session storage, login throttling, safe image loading, image handling for institutions and collections, geocoding, serializers, access-control extensions. |

### Level 2: areas of `kiar-ui/src/app`

| Area | Responsibility |
|---|---|
| `components/admin` | Admin dashboard and editors for mappings, Solr configurations and job templates. |
| `components/dashboard` | Job dashboard (current and history) for managers and viewers, and job logs for managers. |
| `components/institution`, `collection`, `user` | Master data lists, dialogs and image management. |
| `components/session` | Login, profile, forbidden page. |
| `services` | Authentication, route guards per role (`guards.ts`), language, paginator i18n. |

## 8. Cross-cutting concepts

The backend has only a few unit tests (`kiar-ingest/src/test`), so the "guarded by" column names the code that
enforces each concept, not a test.

### 8.1 Domain model

- **Participant**: a data-supplying party (`database/institutions/Participants.kt`). It owns job templates,
  its ingest sub-folder and its documents in Solr (`_participant_`).
- **Institution**: a museum or heritage institution that belongs to a participant. It decides which Solr
  collections it publishes to (`InstitutionsSolrCollections.selected/available`) and is itself published
  to a `MUSEUM` collection.
- **Object collection**: a thematic collection with images, published to a `COLLECTION` collection
  (`database/collections/Collections.kt`).
- **Solr configuration**: a Solr server with its collections (`OBJECT`, `PERSON`, `MUSEUM`, `COLLECTION`,
  each optionally OAI-enabled and with a JSONPath selector) and its image deployments.
- **Entity mapping**: maps source attributes (XPath/JSONPath/column) to Solr fields with a typed value
  parser (`ValueParser`: strings, numbers, dates, WGS84/LV95 coordinates, image file/URL/museumPlus).
- **Job template**: participant + type (`XML`, `JSON`, `EXCEL`, `KIAR`) + mapping + Solr configuration +
  ordered transformers (`DISPLAY`, `SYSTEM`, `RIGHTS`, `UUID`), optionally started automatically by a
  file watcher.
- **Job**: one execution of a template on one input file, with status, counters and logs.

### 8.2 Job lifecycle

`CREATED` → (upload completes) `HARVESTED` → `SCHEDULED` → `RUNNING` → `INGESTED`, or `HARVESTED` again
for a test run. The other outcomes are `FAILED`, `ABORTED`, and `INTERRUPTED` (on server start, any job
still `RUNNING`/`SCHEDULED` is marked `INTERRUPTED`). Jobs from a file watcher start at `HARVESTED`.

- Jobs are meant to run **one at a time** ([ADR-0008](decisions/0008-one-job-at-a-time.md)) and are launched
  on a single-threaded dispatcher. Because the pipeline stages run on `Dispatchers.IO`, that alone doesn't
  stop two jobs from interleaving (#56). Scheduling returns immediately, and a job can't be scheduled twice
  (`IngesterServer.scheduleJob`).
- Abort is cooperative: it sets a flag in the `ProcessingContext`, and the flow stops at the next document.
- File watchers poll every 10 s and wait until the file is unchanged for 5 s. They claim the file by an
  atomic move before creating the job row, and move it back if that fails (`FileWatcher.kt`).
- A test run uses `DummySink`: it validates but neither writes to Solr nor creates deployment folders.

### 8.3 Ingest integrity

- Before the first document, the sink deletes `_participant_:<name>` in every `OBJECT` collection of the
  configuration. After the last document it commits each collection. A failed commit rolls back and fails
  the job, and an unreachable or failing Solr (5xx, I/O) aborts the ingest (`AbstractApacheSolrSink.kt`).
- Each document is validated against the collection's live Solr schema (fields, dynamic fields, required,
  multi-valued, defaults), skipping copy fields and `_version_`/`_random_`. An invalid optional field is
  dropped. An invalid or missing required field rejects the document.
- Routing to collections: the institution must publish to the collection, the object's `_publish_to_`
  must name it (if present), and the collection's JSONPath selector must match (if set)
  (`ApacheSolrSink.kt`).

### 8.4 Outcome reporting

The job **status** reports fundamental failures only: an unparseable file, a failed purge or commit, or
Solr being unreachable. Per-document problems never fail the job. Their outcome goes into the counters
`processed`/`skipped`/`error` and into job logs with a level (`WARNING`, `VALIDATION`, `ERROR`, `SEVERE`)
and a context (`METADATA`, `RESOURCE`, `SYSTEM`) (`ProcessingContext.kt`, `api/model/job/JobLog*.kt`).
Logs are buffered and flushed in batches of 100, and purged after `jobLogRetentionDays`
(`tasks/PurgeJobLogTask.kt`).

Today the counters are derived from log levels, per log entry: `VALIDATION` counts as skipped, `ERROR`
and `SEVERE` count as errors, and `WARNING` counts nothing (`ProcessingContext.log`). The intended
per-document model is [ADR-0013](decisions/0013-job-outcome-semantics.md), tracked in #58.

### 8.5 Security

| Concern | Mechanism | Where |
|---|---|---|
| Authentication | Username/password with BCrypt. A dummy hash equalises timing for unknown users. Failed logins are throttled per user and per address (HTTP 429). | `api/routes/session/Session.kt`, `utilities/LoginThrottle.kt` |
| Sessions | Opaque `SESSIONID` cookie (HttpOnly, SameSite=Lax, `Secure` configurable). Server-side Caffeine store with a 30 min idle timeout; sessions are lost on restart. | `Application.kt`, `utilities/CaffeineSessionStorage.kt` |
| Authorization (role) | Every API route except login, the public OAI/SRU endpoints and `GET /api/version` (ADR-0020) is wrapped in `authorized(roles…)`: 401 without a session, 403 for a wrong role. The public routes share the per-client rate limit. | `api/routes/RoleAuthorization.kt`, `api/routes/Routing.kt` |
| Authorization (tenant) | Non-administrators may only act on their own institution or participant (`requireInstitution`, `requireParticipant`). | `utilities/extensions/AccessControl.kt`, used in the institution, collection, job and template routes |
| Error disclosure | Unhandled exceptions are logged with a reference ID. The client sees only a generic 500 with that reference. | `Application.kt` (StatusPages) |
| Query injection | OAI `set` and SRU queries are parsed and escaped before they reach Solr, and set fields are whitelisted. | `servers/oai/OaiServer.kt#setToFilterQuery`, `servers/sru/SruServer.kt#toSolrQuery` |
| XXE | XML factories disallow DOCTYPE and external entities. | `ingester/parsing/xml/XmlFactories.kt` |
| SSRF / resource abuse | URL images: at most 3 redirects, 100 MB size limit, private and loopback hosts refused unless allowed, and credentials sent only to the trusted host. Image decoding goes through a safe loader. | `ingester/parsing/values/images/providers/URLImageProvider.kt`, `utilities/SafeImageLoader.kt` |
| Path safety | Deployed image names are derived from the document UUID, and a non-UUID skips the deployment. | `ingester/processors/transformers/ImageDeployment.kt` |
| Headers | `X-Frame-Options: DENY`, `nosniff`, `Referrer-Policy: same-origin`. | `Application.kt` |

### 8.6 Persistence

Exposed (JDBC DSL) on SQLite. Table objects map rows to API models (`toJobTemplate()`, `toInstitution()`,
…). Handlers run blocking work on `Dispatchers.IO` (`Routing.kt#io`). The schema is created with
`SchemaUtils.create` when any table is missing (`database/Schema.kt`). There is no migration mechanism.

### 8.7 API contract and OpenAPI

Each route has a `…Doc` description next to its handler (`api/openapi/OpenApiDsl.kt`). Ktor builds the
OpenAPI document at runtime (`/swagger-docs`, Swagger UI at `/swagger-ui`), and `KiarSchemaInference`
keeps enum, number-format and nullability output stable. `./gradlew generateOAS` (server running on
port 7070) writes `doc/oas.json` with version placeholders (§8.10), and `./gradlew openApiGenerate` regenerates `kiar-ui/openapi/`. Run
them as two separate Gradle calls.

### 8.8 Internationalisation

The UI is translated with ngx-translate (`kiar-ui/src/assets/i18n/en.json`, `de.json`). Enum values stay
untranslated. `npm run i18n:check` checks that the two files have the same keys. Solr field names are
German by schema; API, logs and code are English.

### 8.9 Configuration and logging

`config.json` (path as the first argument, default `./config.json`) is the single source of runtime
settings. In Docker it is generated from `KIAR_*` variables on first start (`docker/entrypoint.sh`).
The container runs as the user it is started with (`--user`, [ADR-0019](decisions/0019-container-user-set-at-runtime.md)).
Before the server starts, the entrypoint checks that the database, ingest and log folders, and the config folder when
`config.json` has to be generated, are writable for that user. It stops with a message naming the folder otherwise.
Image deployment targets are checked when a job starts (`checkDeploymentTarget` in
`ingester/processors/transformers/ImageDeployment.kt`). So are the `IMAGE_FILE` attributes of the job's mapping: each
needs a `source` parameter, the folder the image paths must be inside of, as the server sees it (`checkImageSources`
in `ingester/parsing/values/images/FileImageValueParser.kt`). A job that fails either check fails before its first
document.
Log4j2 writes to `logPath` (`kiar-ingest/src/main/resources/log4j2.xml`).
`ingester/processors/transformers/ImageDeployment.kt`).
Log4j2 writes to `logPath` (`kiar-ingest/src/main/resources/log4j2.xml`): KIAR's own messages from `debug` up, other
libraries from `warn` up. The console (`docker logs`) shows KIAR's errors and other libraries' warnings.

### 8.10 Versioning

The git tag `vX.Y.Z` is the only place a release version is set ([ADR-0020](decisions/0020-product-version-derived-from-the-git-tag.md)).
The root `build.gradle.kts` derives the version with `git describe`: `X.Y.Z` on a tagged, clean commit,
`X.Y.Z-<n>-g<commit>` (plus `-dirty`) otherwise, and `0.0.0-unknown` without git. It also records the commit and the
commit time, not the build time. `-PkiarVersion`, `-PkiarCommit` and `-PkiarCommittedAt` override the three values,
and `./gradlew -q printVersion` prints the version for scripts and CI. Every component reports the same values:

| Where | How |
|---|---|
| Backend | `kiar-build.properties`, generated into the resources and read by `BuildInfo`; jar manifest `Implementation-Version` |
| API | `GET /api/version` (public), `info.version` and `info.x-commit` of the served OpenAPI document |
| Dashboard | `--define KIAR_VERSION` in `buildFrontend`, read in `src/environments/build-version.ts` (`dev` outside Gradle); footer, about dialog, and a reload warning when the server's version differs (`services/version.service.ts`) |
| Outbound | Nominatim `User-Agent` (`utilities/Geocoding.kt`) |
| Docker image | build arguments `KIAR_BUILD_VERSION`, `KIAR_BUILD_COMMIT`, `KIAR_BUILD_COMMITTED_AT` (the build context has no `.git`); OCI labels |

The committed `doc/oas.json` carries the placeholders `0.0.0` and `unknown` (written by `generateOAS`), so that it
changes only when the contract does.

Releases are cut by pushing such a tag on `main` ([ADR-0021](decisions/0021-releases-cut-by-version-tag.md)).
`.github/workflows/release.yml` checks that the tag builds as exactly its version, runs the build with tests, builds
the image from the `Dockerfile` and smoke-tests it, and only then publishes the image on GHCR (moving tags by
`.github/scripts/moving-tags.sh`) and the GitHub release with its notes, the distribution archives and the stamped
`oas.json`. Pull requests that change the release path run the same job as a dry run. The procedure is in
[RELEASING.md](RELEASING.md).

## 9. Architecture decisions

Decisions are recorded in [decisions/](decisions/README.md), which is the index. The choices in §4 link
to their records. Further records cover the technology choices (Ktor: ADR-0004; SQLite and Exposed: ADR-0005),
schema validation (ADR-0010; see §8.3), outcome reporting (ADR-0013; see §8.4), object identity (ADR-0014),
rights (ADR-0015), sessions and authorization (ADR-0016 and ADR-0017; see §8.5), the handling of
security fixes (ADR-0018), the container user (ADR-0019; see §8.9), the product version (ADR-0020; see §8.10)
and releases (ADR-0021; see §8.10).

## 10. Quality requirements

| Scenario | Expectation | Checked by |
|---|---|---|
| Solr becomes unreachable halfway through an ingest | The job ends `FAILED`. Purge and partial adds are rolled back, and the previous data stays visible. | Code only (`AbstractApacheSolrSink.isFatalSolrFailure`, `abort`); no test |
| An export contains one malformed entry among thousands | That entry is counted and logged, and all others are ingested. The job ends `INGESTED`. | Code only (`ingester/parsing/xml/XmlParsingContext.kt`, `ApacheSolrSink`); no test |
| A file is still being copied into the watched folder | It isn't picked up until it is unchanged for 5 s. | Code only (`FileWatcher.isSettled`) |
| The server restarts during a job | The job is marked `INTERRUPTED` on start and can be rescheduled. | Code only (`IngesterServer.init`) |
| A manager requests another institution's job, image or template | HTTP 403. | Code only (`AccessControl.kt`) |
| A harvester sends a crafted OAI `set` or SRU query | No Solr syntax is injected: the request is rejected or searched as escaped text. | Code only (`setToFilterQuery`, `toSolrQuery`) |
| Someone guesses passwords for one account | They get HTTP 429 after the per-user limit within the window. | Code only (`LoginThrottle`) |

## 11. Risks and technical debt

| Item | Impact | Tracked |
|---|---|---|
| No backend tests (`kiar-ingest/src/test` doesn't exist); the frontend has only two specs (`app.component.spec.ts`, `login.component.spec.ts`) | The scenarios in §10 are guarded by code review alone. | #51 |
| No schema migrations: `Schema.kt` only creates missing tables | Column changes need manual SQL on existing databases. | #52 |
| Purge-then-add relies on Solr not committing in between (server-side `autoCommit`/`autoSoftCommit` config) | With auto-commit enabled, a participant's data can be briefly or permanently missing after a failed ingest. | #53 |
| Commits are per collection: one collection can commit while the next fails and rolls back | Collections of one configuration can disagree after a failed commit. | Accepted: [ADR-0009](decisions/0009-purge-and-replace-per-participant.md) |
| Jobs can interleave although they are meant to run one at a time | Concurrent purge, commit and rollback on a shared collection can discard or expose another job's data. | #56 |
| One job thread for all participants | A long ingest delays every other job. | Accepted: [ADR-0008](decisions/0008-one-job-at-a-time.md) |
| In-memory sessions | Every restart logs everyone out; single instance only. | Accepted: [ADR-0016](decisions/0016-server-side-sessions.md) |
| Dead code: `database/publication/Records.kt` isn't in `Schema` and isn't used; `Config.cli` is never read | Misleads readers. | #54 |
| Committed generated client (`kiar-ui/openapi/`) and generator version drift | Regenerating produces large diffs that are unrelated to the API change. | Accepted: [ADR-0012](decisions/0012-generated-api-client.md) |
| Geocoding depends on the public Nominatim service | Saving institutions depends on an external, rate-limited service. | #55 |

## 12. Glossary

| Term | Meaning |
|---|---|
| KIAR | The data ingest portal this project implements; also the name of its archive format. |
| KIAR file | ZIP archive with XML/JSON metadata entries and resource files (`kiar/KiarFile.kt`). |
| Participant | Party that supplies data and owns job templates, an ingest folder and its documents in Solr. |
| Job template | Reusable configuration of an ingest: source type, mapping, Solr configuration, transformers. |
| Harvest | Receiving the input file of a job (upload or watcher), which leads to status `HARVESTED`. |
| Ingest | Running the pipeline and writing to Solr, which leads to status `INGESTED`. |
| Test run | Ingest with `DummySink`: validation and logs, without writing to Solr. |
| Image deployment | Target folder, format and maximum size for preview images. |
| Selector | JSONPath filter on a Solr collection that decides which documents it receives. |
| Rights statement | Rights information normalised to rightsstatements.org and Creative Commons (`_rights_`, `_rights_long_`, `_rights_url_`) by the `RIGHTS` transformer ([ADR-0015](decisions/0015-normalise-rights-statements.md)). |
| LV95 / WGS84 | Swiss and global coordinate reference systems supported by the coordinate parsers. |

## Omitted sections

- **6. Runtime view**: the one non-trivial runtime flow, the ingest job, is described in §8.2 and §8.3.
- **7. Deployment view**: covered by [DOCKER.md](DOCKER.md), `Dockerfile` and `docker-compose.yml`
  (single container, volumes for config, db, ingest, logs and media).
