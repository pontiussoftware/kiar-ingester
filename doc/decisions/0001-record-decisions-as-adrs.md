# ADR-0001: Record architecture, domain and process decisions as ADRs

| | |
|---|---|
| **Status** | Proposed (accepted when the introducing branch merges) |
| **Kind** | process |
| **Date** | 2026-11-02 |
| **Origin** | Introduction of the development process ([process.md](../process.md)) |
| **Deciders** | Ralph Gasser |

## Context

KIAR Ingester's defining decisions were made over time and survive only in guidelines, comments in code and the
memory of the people who made them. Coding agents and new contributors
re-derive or re-propose them. The same applies to domain decisions (which standards to follow, how to model
rights or provenance), which are even less visible in code.

## Decision

We record every decision that a later reader would otherwise have to reverse-engineer as an Architecture
Decision Record in `doc/decisions/NNNN-<slug>.md`, following `template.md`:

- one numbered sequence for all kinds, with a `Kind` field: *architecture*, *domain* or *process*;
- status *Proposed* while the originating spec or decision issue is open, *Accepted* when it merges,
  *Deprecated* or *Superseded by ADR-NNNN* afterwards; an accepted ADR is never edited in substance;
- `README.md` in the same folder is the index; `doc/architecture.md` links to ADRs instead of repeating
  their rationale.

Decisions that predate this record are backfilled with *Origin: backfilled*.

## Consequences

**Positive**

- Rationale is findable by number and stays next to the code it concerns.
- Specs can reference decisions instead of re-arguing them; reviewers can ask "which ADR?".

**Negative**

- Writing an ADR costs ten minutes; the temptation to skip it is real. The spec template's *Decisions
  needed* section and the PR template counter this.
- Backfilled ADRs reconstruct rationale after the fact and may be incomplete.

## Alternatives considered

- **Decisions only in `AGENTS.md`** — rejected: it states the rule, not the reasons or the alternatives,
  and it would grow without bound.
- **Separate folders per kind** — rejected: two or three sequences to search and number for no gain.
- **Decision log as one file** — rejected: merge conflicts and no stable link target per decision.
