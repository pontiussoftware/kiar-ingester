# ADR-0009: Replace a participant's documents in full on every ingest

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | domain |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

Participants deliver complete exports, not change sets. Source systems don't reliably provide deletions or modification dates, so keeping Solr in sync with an export means detecting which objects disappeared.

## Decision

Every ingest is a full refresh per participant. Before the first document, the sink deletes `_participant_:<name>` (escaped) in every `OBJECT` collection of the configuration. It then adds all documents and commits each collection. A failed commit or an unreachable Solr rolls back and fails the job, so the previous data stays visible (`ingester/processors/sinks/AbstractApacheSolrSink.kt`). `ParticipantGuard` ensures every document belongs to the job's participant.

## Consequences

**Positive**

- Deletions in the source take effect without any delta tracking. The result is exactly the last export.
- A failed ingest leaves the previous state in place.

**Negative**

- It relies on Solr not committing between purge and commit: with server-side `autoCommit` or `autoSoftCommit`, data can go missing (architecture §11).
- Commits are per collection, so one collection can commit while the next rolls back.
- Every ingest rewrites all of a participant's documents, however little changed.

## Alternatives considered

- **Delta ingest (upsert, plus deletes from a manifest)**: rejected, because the sources can't provide reliable deletions.
- **Ingest into a staging collection and swap aliases**: not chosen. Collections are shared by participants, so a swap would affect everyone.
