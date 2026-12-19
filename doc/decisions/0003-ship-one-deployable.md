# ADR-0003: Ship KIAR Ingester as one deployable

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

KIAR Ingester has four parts: the dashboard (an Angular SPA), the JSON API, the ingest engine, and the public OAI-PMH/SRU endpoints. It is run by a small team for a limited number of participants. Running each part separately would mean several processes to operate, cross-origin traffic between the SPA and the API, and shared state (jobs, configuration) that has to be synchronised.

## Decision

We build and run KIAR Ingester as a single JVM process. The Ktor/Netty server (`Application.kt`) serves the SPA from the classpath (`singlePageApplication`, `html/browser` from the `kiar-ui` artifact that `kiar-ingest/build.gradle.kts` depends on). The same process serves the API under `/api`, runs the `IngesterServer` with its file watchers and timer tasks, and answers OAI-PMH and SRU requests. A deployment is one container (`Dockerfile`, `docker-compose.yml`).

## Consequences

**Positive**

- One artifact to build, version and deploy. The API is same-origin, so CORS is only needed in development.
- Jobs, configuration and sessions live in one process, with no inter-service protocol.

**Negative**

- Single instance only. Sessions are held in memory (ADR-0016) and SQLite has one writer (ADR-0005).
- A long ingest shares CPU and memory with the dashboard and the public endpoints.
- A frontend change needs a backend release.

## Alternatives considered

- **Separate frontend hosting (static server or CDN)**: rejected, because it adds CORS and a second deployment for no operational gain at this scale.
- **Separate ingest worker and publication service**: rejected, because it would need a job queue and shared storage between services.
