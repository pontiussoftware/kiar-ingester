# ADR-0011: Publish via OAI-PMH and SRU directly from Solr

| | |
|---|---|
| **Status** | Proposed |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

Aggregators (such as Europeana) and portals harvest KIAR data through standard protocols. The ingested data already lives in Solr, one document per object, in per-purpose collections.

## Decision

The public endpoints `GET/POST /api/{collection}/oai-pmh` and `GET /api/{collection}/sru` query Solr directly (`servers/oai/OaiServer.kt`, `servers/sru/SruServer.kt`). They map Solr documents to Dublin Core, Europeana EDM or raw Solr XML on the fly (`servers/mapper/`). No local copy of the records is kept. Publication is switched on per collection (OAI and SRU flags on the collection configuration), OAI sets are derived from whitelisted fields, and resumption tokens are kept in a bounded in-memory cache.

## Consequences

**Positive**

- What is harvested is exactly what Solr holds, with nothing to synchronise.
- New collections can be published by configuration.

**Negative**

- Harvesters depend on Solr's availability and load. Rate limits and bounded paging protect it (#13).
- Every record's `datestamp` (and `earliestDatestamp`) is the constant `2024-01-01` (`OaiServer.kt`), so selective harvesting by date doesn't work: harvesters have to harvest in full. With the full refresh (ADR-0009) there is no change date to report.
  *To confirm:* is full harvesting acceptable, or should `datestamp` come from a field set at ingest?
- Resumption tokens don't survive a restart.

## Alternatives considered

- **A local record store for publication**: rejected, because it would be a second copy to keep consistent.
- **Using Solr's own handlers for publication**: rejected, because Solr doesn't speak OAI-PMH/SRU or EDM, and exposing Solr would leak internal fields.
