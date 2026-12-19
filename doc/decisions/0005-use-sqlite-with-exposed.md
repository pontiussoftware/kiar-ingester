# ADR-0005: Use SQLite with Exposed as the only local store

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

KIAR Ingester stores users, institutions, configuration, job templates, jobs and job logs locally. Until 2025-10 this data lived in JetBrains Xodus, an embedded key-value/entity store. PR #3 (commits 44b0686 and c368b02) moved it to SQLite, with one-off migration code that has since been removed. The move was made because JetBrains deprecated Xodus, and SQLite is the more solid option for an embedded store: it is mature, widely used and well supported by tools.

## Decision

We store all local state in one SQLite database, accessed through Exposed's JDBC DSL. Table objects in `database/` map rows to the API models. The connection uses `foreign_keys=on` and serialisable isolation (`Application.kt`). On start, `SchemaUtils.create` creates any missing tables (`database/Schema.kt`).

## Consequences

**Positive**

- A mature, maintained storage engine in place of a deprecated one.
- One file to back up. Referential integrity is enforced by the database, and the data can be read with any SQLite tool.
- No database server to operate.

**Negative**

- One writer at a time and a single node. This fits ADR-0003, but rules out horizontal scaling.
- There is no migration mechanism, so a column change needs manual SQL on every existing database (architecture §11). This needs its own decision if schema changes become frequent.

## Alternatives considered

- **Keep Xodus**: rejected, because it is deprecated by JetBrains and has no future maintenance.
- **PostgreSQL**: not chosen, because it adds a server to operate for data that fits comfortably in an embedded store.
