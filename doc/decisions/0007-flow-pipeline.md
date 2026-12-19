# ADR-0007: Process an ingest as a linear Kotlin Flow pipeline

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

An ingest reads one input file, which can hold tens of thousands of documents and images. Each document is parsed, enriched, has its images deployed, and is validated and written to one or more Solr collections. Holding a whole export in memory isn't viable, and the stages differ per job template.

## Decision

We build each ingest as a linear pipeline: Source → transformers (in template order) → `ParticipantGuard` → `ImageDeployment` → Sink. It is assembled by `Job.toPipeline` (`api/model/job/Job.kt`) from the `Source`, `Transformer` and `Sink` interfaces in `ingester/processors/`, and each stage contributes a Kotlin `Flow` that consumes its input lazily. A `ProcessingContext` carries the job's state, counters, logs and abort flag through all stages. Stages that must always run, such as `ParticipantGuard` and `ImageDeployment`, are added by `toPipeline`, not by configuration.

## Consequences

**Positive**

- Streaming with bounded memory, one document at a time.
- Stages compose freely, and a test run swaps the Solr sink for `DummySink`.
- Abort works cooperatively at document boundaries.

**Negative**

- Strictly linear: no fan-out or parallel processing within a job.
- Errors have to be classified inside each stage, as document-level or job-level (ADR-0013).

## Alternatives considered

- **Load, transform, then write in batches**: rejected because of memory use on large exports.
- **A general dataflow or ETL framework**: rejected, because a linear chain doesn't justify the dependency.
