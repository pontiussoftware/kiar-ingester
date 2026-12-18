# ADR-0012: Generate the Angular API client from the server's OpenAPI document

| | |
|---|---|
| **Status** | Proposed |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

The dashboard calls about 65 API operations. Hand-written client code and DTO interfaces drift from the server, and drift only shows up at runtime.

## Decision

The server describes every route at runtime with the OpenAPI DSL (`api/openapi/`), and `KiarSchemaInference` keeps the output stable for the generator. `./gradlew generateOAS` (with the server running on port 7070) writes `doc/oas.json`. `./gradlew openApiGenerate` then generates the Angular client into `kiar-ui/openapi/`, as a separate run. Both are committed generated artifacts: they are always regenerated as a whole and never edited by hand.

## Consequences

**Positive**

- The client and its types always match the server; an API change shows up as a compile error in the UI.
- `doc/oas.json` documents the API for other consumers.

**Negative**

- Regeneration needs a running server and two Gradle runs.
- A generator version bump rewrites the whole client, producing large unrelated diffs (#42).
- The server code is the source of truth (code-first), so the contract isn't reviewed before it's implemented. Specs (ADR-0002) should state API changes explicitly.

## Alternatives considered

- **Hand-written client**: rejected because of drift.
- **Contract-first (handwritten OpenAPI, server stubs generated)**: not chosen. Ktor's runtime description keeps the contract next to the handler.
- **Generating at build time without committing the output**: not chosen. The committed client makes API changes visible in review and keeps the frontend build independent of a running server.
