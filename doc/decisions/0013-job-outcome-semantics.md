# ADR-0013: Report ingest outcomes on two levels: job status and per-document counters

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | domain |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

An export with thousands of objects almost always contains some faulty entries. If every faulty entry failed the job, no participant's data would ever be published. If nothing failed the job, real breakdowns (an unparseable file, Solr down) would go unnoticed. An audit in 2026-09 found that the counters were derived from log levels and didn't reflect what happened to each document.

The rules below were stated by the project lead on 2026-09-29.

## Decision

- **Job status** reports fundamental failures only: an unparseable file, a failed purge or commit, or an unreachable Solr. They lead to `FAILED`. Problems with individual documents never fail the job.
- **Counters** count each document once, by its worst outcome, and the dashboard shows them as green, orange or red:
  - `processed` (green): ingested, data fine;
  - `skipped` (orange): ingested, needs review when convenient;
  - `error` (red): not ingested, or data erroneous.
- **Job logs** (level plus context `METADATA`/`RESOURCE`/`SYSTEM`) carry the per-document detail.
- Specific rules:
  - Broken XML fails the job only if the file can't be parsed at all. A problem inside an entry skips that entry (red).
  - A document that is skipped in any target collection counts as an error, and the log names the collection.
  - "Image smaller than the maximum size" is a warning (orange).

**Partly implemented:** the job-status rules hold in the code. The counter rules don't yet: `ProcessingContext.log` still derives the counters from log levels, per log entry rather than per document (validation rejections count orange, warnings count nothing). Tracked in #58.

## Consequences

**Positive**

- Participants see at a glance whether their data arrived (status), and how much needs attention (counters).
- One bad record never blocks publication of the rest.

**Negative**

- Every new error path must be classified as job-level or document-level. A wrong classification is a bug.
- A job can end `INGESTED` with many red documents, so participants must read the counters, not only the status.

## Alternatives considered

- **Fail the job above an error threshold**: not chosen. A threshold is arbitrary and would withhold valid data.
- **Derive counters from log levels**: rejected (the audit finding above). This is still the current implementation (#58).
