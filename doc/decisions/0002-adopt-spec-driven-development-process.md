# ADR-0002: Adopt the organisation's spec-driven development process

| | |
|---|---|
| **Status** | Proposed (accepted when the introducing branch merges) |
| **Kind** | process |
| **Date** | 2026-12-18 |
| **Origin** | #46 |
| **Deciders** | Ralph Gasser |

## Context

Changes to KIAR Ingester used to be planned in conversation and reviewed only as code. That works for
small fixes. For larger changes, misunderstandings surface late, the reasons behind a design are lost,
and coding agents have to re-derive the project's rules every time. The organisation has a shared
process and tooling for this: the `spec-driven` plugin from `pontiussoftware/agent-skills`, with
`/spec`, `/plan`, `/implement`, `/decide` and `/process-init`. The issue-first and branch-naming part of
the process was already followed by hand for #5–#44.

## Decision

We follow the process in [doc/process.md](../process.md): issue → branch `<type>/<issue>-<slug>` from
`main` → spec reviewed in a draft PR → plan → implementation that records deviations → PR that links all
of it, with decisions recorded as ADRs ([ADR-0001](0001-record-decisions-as-adrs.md)).

Concretely:

- `doc/process.md` is the single source of truth for the process. Its *Parameters* table configures the
  skills.
- The project enables `spec-driven@pontius` for every contributor through the committed
  `.claude/settings.json`.
- Issues are filed through the forms in `.github/ISSUE_TEMPLATE/`, and PRs follow
  `.github/PULL_REQUEST_TEMPLATE.md`.
- `enhancement` issues and `needs-spec` bugs get the full chain. Other bug fixes and chores go straight to
  a branch and a PR.

## Consequences

**Positive**

- Larger changes are reviewed as a spec before any code exists, so misunderstandings are cheaper to fix.
- The issue number links the issue, branch, spec, plan, ADRs, commits and PR without a separate
  traceability matrix.
- The process and its tooling are shared with the organisation's other projects, so contributors and
  agents find the same structure everywhere.

**Negative**

- Every enhancement now waits for a spec review before implementation starts.
- The plugin is maintained outside this repository. A behaviour change there (with `autoUpdate`) changes
  how the skills act here, though `doc/process.md` stays authoritative.
- Specs, plans and ADRs must be kept up to date, or they mislead more than they help.

## Alternatives considered

- **Keep the informal process (issue, branch, PR)**: rejected. It leaves larger changes unreviewed
  until the code exists and keeps no record of why things were decided.
- **A project-specific process**: rejected. It would duplicate the organisation's tooling and drift
  from the other projects for no gain.
