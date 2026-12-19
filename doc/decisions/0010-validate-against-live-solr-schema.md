# ADR-0010: Validate documents against the live Solr schema

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

The Solr schemas that KIAR publishes to are owned outside this project, and their field names follow German conventions (`ingester/solrj/Field.kt`). They can change without a KIAR release. A document that doesn't fit the schema makes Solr reject the whole add request.

## Decision

Before writing, the sink validates every document against the schema of each target collection, fetched from Solr (`ingester/processors/sinks/AbstractApacheSolrSink.kt`, with `FieldValidator.kt`). Fields, dynamic fields, required and multi-valued flags, and defaults are checked. Copy fields and `_version_`/`_random_` are skipped. An invalid optional field is dropped with a log entry, and an invalid or missing required field rejects the document.

## Consequences

**Positive**

- KIAR follows schema changes without a code change, and a broken document never breaks a batch.
- Per-field log entries tell participants exactly what to fix.

**Negative**

- Schema problems surface at ingest time, not when a mapping is configured.
- Every ingest needs schema requests to every target collection.

## Alternatives considered

- **A static field catalogue in code**: rejected, because it would drift from the externally owned schemas.
- **No validation (let Solr reject)**: rejected, because one bad document would fail a whole batch and the error messages are poor.
