# Decision records

Architecture, domain and process decisions, one numbered sequence, written from [template.md](template.md).
An accepted record is never edited in substance; a changed decision is a new record that supersedes it.
See [../process.md](../process.md) for when a record is written and [ADR-0001](0001-record-decisions-as-adrs.md)
for why.

| # | Decision | Kind | Status |
|---|---|---|---|
| [0001](0001-record-decisions-as-adrs.md) | Record architecture, domain and process decisions as ADRs | process | Accepted |
| [0002](0002-adopt-spec-driven-development-process.md) | Adopt the organisation's spec-driven development process | process | Accepted |
| [0003](0003-ship-one-deployable.md) | Ship KIAR Ingester as one deployable | architecture | Accepted |
| [0004](0004-use-ktor.md) | Use Ktor as the HTTP server framework | architecture | Accepted |
| [0005](0005-use-sqlite-with-exposed.md) | Use SQLite with Exposed as the only local store | architecture | Accepted |
| [0006](0006-configuration-as-data.md) | Keep ingest configuration as data edited in the dashboard | architecture | Accepted |
| [0007](0007-flow-pipeline.md) | Process an ingest as a linear Kotlin Flow pipeline | architecture | Accepted |
| [0008](0008-one-job-at-a-time.md) | Run ingest jobs one at a time | architecture | Accepted |
| [0009](0009-purge-and-replace-per-participant.md) | Replace a participant's documents in full on every ingest | domain | Accepted |
| [0010](0010-validate-against-live-solr-schema.md) | Validate documents against the live Solr schema | architecture | Accepted |
| [0011](0011-publish-from-solr.md) | Publish via OAI-PMH and SRU directly from Solr | architecture | Accepted |
| [0012](0012-generated-api-client.md) | Generate the Angular API client from the server's OpenAPI document | architecture | Accepted |
| [0013](0013-job-outcome-semantics.md) | Report ingest outcomes on two levels: job status and per-document counters | domain | Accepted |
| [0014](0014-stable-object-uuids.md) | Identify objects by a UUID that is stable across ingests | domain | Accepted |
| [0015](0015-normalise-rights-statements.md) | Normalise rights to rightsstatements.org and Creative Commons | domain | Accepted |
| [0016](0016-server-side-sessions.md) | Use server-side, in-memory sessions | architecture | Accepted |
| [0017](0017-roles-scoped-to-tenant.md) | Authorize by three roles, scoped to the user's institution and participant | domain | Accepted |
| [0018](0018-public-security-issues.md) | File security fixes as public issues with minimal detail | process | Accepted |
| [0019](0019-container-user-set-at-runtime.md) | The container runs as a user set at runtime with --user | architecture | Accepted |
| [0020](0020-product-version-derived-from-the-git-tag.md) | The product version is derived from the git tag, and every component of a build reports it | process | Accepted |
| [0021](0021-releases-cut-by-version-tag.md) | Releases are cut by pushing a version tag, and a workflow builds, checks and publishes them | process | Proposed |
