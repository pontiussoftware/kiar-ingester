# ADR-0008: Run ingest jobs one at a time

| | |
|---|---|
| **Status** | Proposed |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

An ingest purges and re-adds a participant's documents in shared Solr collections (ADR-0009) and writes image files. Jobs that run concurrently on the same collections would compete for Solr commits and rollbacks, because Solr transactions are per collection, not per client. They would also compete for the single SQLite writer (ADR-0005).

## Decision

We run jobs on a single-threaded executor (`IngesterServer`: `Executors.newSingleThreadExecutor`, used as a coroutine dispatcher). Scheduling returns immediately, and a job can't be scheduled twice (`IngesterServer.scheduleJob`). On server start, jobs still `RUNNING` or `SCHEDULED` are marked `INTERRUPTED` and can be rescheduled.

## Consequences

**Positive**

- No concurrent commits or rollbacks on a Solr collection, so a rollback can only discard the current job's changes.
- Predictable resource use, and simple reasoning about job state.

**Negative**

- A long ingest delays every other participant's jobs (architecture §11).
- The executor's queue is in memory: queued jobs don't survive a restart, though they are marked `INTERRUPTED`.

## Alternatives considered

- **A thread pool with per-collection locking**: deferred. It is worth revisiting when waiting times become a problem.
- **An external job queue**: rejected, because it contradicts ADR-0003.
