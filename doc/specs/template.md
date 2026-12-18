# <Title of the change>

<!-- Copy to doc/specs/<issue>-<slug>.md. Delete the HTML comments as you fill the sections. -->

| | |
|---|---|
| **Issue** | #<issue> |
| **Status** | Draft <!-- Draft → Reviewed → Implemented → Superseded by <link> --> |
| **Branch** | `<type>/<issue>-<slug>` |
| **Plan** | `doc/plans/<issue>-<slug>.md` <!-- once it exists --> |
| **Decisions** | <!-- ADR-NNNN, … or "none" --> |
| **Author / date** | <name>, <YYYY-MM-DD> |

## 1. Context

<!-- Why this change is needed, in the words of the ticket, plus the *verified* current state: what the
code does today, with file references. A reviewer must be able to check every claim here. -->

## 2. Goals and non-goals

**Goals**

- <!-- what this change achieves, one line each -->

**Non-goals**

- <!-- what it explicitly leaves out, so the reviewer can object now rather than in the PR -->

## 3. Requirements

<!-- Numbered, testable statements. Functional requirements say what the system does; quality
requirements say how well (performance, security, compatibility). Each one must be coverable by a plan
step and checkable by an acceptance criterion. -->

| # | Requirement |
|---|---|
| R1 | |
| R2 | |

## 4. Design outline

<!-- How the change fits the architecture (doc/architecture.md): which modules and layers it touches,
new or changed API routes, schema changes, frontend surfaces. Sketch, not plan: no step order here. -->

**Invariants touched** <!-- from AGENTS.md; "none" is a valid and useful answer -->

- <!-- e.g. Route authorization: new routes under /api/v1/… inside authenticate(REALM_BEARER) -->

## 5. Acceptance criteria

<!-- Observable outcomes a reviewer or test can confirm. Map each to the requirements it proves. -->

| # | Criterion | Proves |
|---|---|---|
| A1 | | R1 |

## 6. Decisions needed

<!-- Choices this spec cannot make alone. Each becomes an ADR (doc/decisions/) before the plan is written,
or is explicitly deferred here with a reason. -->

- [ ] <decision> → ADR-NNNN / deferred because …

## 7. Open questions

<!-- Anything the reviewer must answer. Remove the question or move its answer into the sections above
once resolved; a Reviewed spec has no open questions. -->

## 8. Review log

| Date | Reviewer | Outcome |
|---|---|---|
| | | <!-- Reviewed / changes requested: … --> |
