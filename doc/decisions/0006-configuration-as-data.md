# ADR-0006: Keep ingest configuration as data edited in the dashboard

| | |
|---|---|
| **Status** | Proposed |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

Participants deliver exports from different collection management systems (museumPlus, culture.web and others) in XML, JSON, Excel or KIAR form. Each export has its own structure and conventions, and new participants join over time. If every new export format needed code, every onboarding would need a release.

## Decision

We model everything that varies per source or target as data in SQLite, edited by administrators in the dashboard:

- Solr configurations with their collections, selectors and image deployments (`database/config/SolrConfigs.kt`);
- entity mappings from source paths (XPath, JSONPath, column) to Solr fields, each with a typed value parser (`api/model/config/mappings/`);
- job templates that combine participant, source type, mapping, Solr configuration and an ordered list of transformers (`DISPLAY`, `SYSTEM`, `RIGHTS`, `UUID`).

Code changes are reserved for new *kinds* of things: a new source type, value parser or transformer.

## Consequences

**Positive**

- A new participant or export variant is onboarded without a release.
- Administrators can change a mapping and check it at once with a test run (`DummySink`).

**Negative**

- Configuration isn't versioned or reviewed like code, and a bad mapping change takes effect on the next ingest.
- The configuration model and its editors (`kiar-ui/src/app/components/admin`) are a substantial part of the code base.
- Credentials for Solr and image sources are stored in the database (tracked in #31).

## Alternatives considered

- **Mappings as code (one adapter per CMS)**: rejected, because every onboarding would need a developer and a release.
- **Configuration files (YAML/JSON) in the deployment**: rejected, because it would leave administrators without a UI or test runs, and changes would require file access to the server.
