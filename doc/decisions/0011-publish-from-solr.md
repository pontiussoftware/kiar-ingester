# ADR-0011: Publish via OAI-PMH and SRU directly from Solr

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

Aggregators (such as EUROPEANA) and portals harvest KIAR data through standard protocols. The ingested data already lives in Solr, one document per object, in per-purpose collections.

## Decision

The public endpoints `GET/POST /api/{collection}/oai-pmh` and `GET /api/{collection}/sru` query Solr directly (`servers/oai/OaiServer.kt`, `servers/sru/SruServer.kt`). They map Solr documents to Dublin Core, EUROPEANA EDM or raw Solr XML on the fly (`servers/mapper/`). No local copy of the records is kept. Publication is switched on per collection (OAI and SRU flags on the collection configuration), OAI sets are derived from whitelisted fields, and resumption tokens are kept in a bounded in-memory cache.

## Consequences

**Positive**

- What is harvested is exactly what Solr holds, with nothing to synchronise.
- New collections can be published by configuration.

**Negative**

- Harvesters depend on Solr's availability and load. Rate limits and bounded paging protect it (#13).
- Selective harvesting by date isn't supported. Every record's `datestamp` (and `earliestDatestamp`) is the constant `2024-01-01` (`OaiServer.kt`), so harvesters always harvest in full. This follows from the full refresh (ADR-0009): entries are replaced in batches, so there is no meaningful change date per record. `from`/`until` are therefore to be evaluated against this constant datestamp. **Not yet implemented:** today they filter on the content field `date`. Tracked in #57.
- Resumption tokens don't survive a restart.

## Alternatives considered

- **A local record store for publication**: rejected, because it would be a second copy to keep consistent.
- **Per-record datestamps for selective harvesting**: rejected. Under purge and replace, every record would carry the date of the last ingest, which tells a harvester nothing.
- **Using Solr's own handlers for publication**: rejected, because Solr doesn't speak OAI-PMH/SRU or EDM, and exposing Solr would leak internal fields.
