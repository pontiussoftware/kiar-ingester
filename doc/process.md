# Development process

How a change travels from an idea to merged code in KIAR Ingester, and which artifacts it leaves behind.
The process is deliberately small: one ticket, one branch, one spec, one plan, one pull request, and a
decision record whenever something was decided that a later reader must not have to rediscover.

This document is the single source of truth for the process. The agent skills in the
`spec-driven` plugin (see [Tooling](#tooling)) read the [Parameters](#parameters) table below, so changing
a path or a branch convention here changes what the skills do.

## The chain

Every non-trivial change leaves this trail, each link named after the GitHub issue number:

```
issue #123 → branch feature/123-slug → doc/specs/123-slug.md → doc/plans/123-slug.md → ADRs → PR → commits "(#123)"
```

- The **issue** says what is needed and why. It is the only place a need is allowed to originate.
- The **spec** says what will be built, precisely enough to be reviewed by a human before any code exists.
- The **plan** says how the spec will be built, step by step, and is updated while it is executed.
- A **decision record (ADR)** captures each architecture, domain or process decision with its rationale.
- The **pull request** links all of the above and is the review of the implementation.

## Steps and gates

### 1. Ticket

Every need is filed as a GitHub issue using one of the forms in `.github/ISSUE_TEMPLATE/`:

| Form | Label | When |
|---|---|---|
| Feature | `enhancement` | Something new or changed in behaviour. Gets a spec. |
| Bug report | `bug` | Something broken. Gets a spec only when it is labelled `needs-spec`. |
| Decision | `decision` | A decision that is not tied to a single feature. Produces an ADR, no branch. |
| Custom | `triage` | Anything else, to be sorted into one of the above. |

The feature form already asks for scope, acceptance criteria, affected areas and expected decisions, so a
well-filled ticket is most of the spec. Keep the ticket as the record of the *need*; refine the *solution*
in the spec, not by editing the ticket.

### 2. Spec

Gate: the issue exists and is labelled for a spec.

1. Create the branch from the base branch, named `<type>/<issue>-<slug>` (see [Parameters](#parameters)).
2. Write `doc/specs/<issue>-<slug>.md` from `doc/specs/template.md`. The spec is derived from the issue,
   `AGENTS.md`, `doc/architecture.md`, the existing decision records and the current code. Statements about
   the current state must be verified against the code, with file references.
3. Requirements are numbered (`R1`, `R2`, …) and acceptance criteria (`A1`, `A2`, …) refer to them. This is
   what makes a plan's coverage checkable.
4. Decisions the spec needs are listed under *Decisions needed*. Each becomes an ADR (status *Proposed*)
   before the plan is written, or is explicitly deferred to implementation.
5. Commit the spec as the first commit on the branch, push, and open a **draft pull request**. The draft PR
   is where the spec is reviewed; implementation continues in the same PR.

Gate: a human reviewer sets the spec's status to *Reviewed* and records it in the spec's review log.
Nothing is planned or built from a *Draft* spec.

### 3. Plan

Gate: the spec is *Reviewed*.

Write `doc/plans/<issue>-<slug>.md` from `doc/plans/template.md`: an ordered list of steps, each with the
files it touches, the tests it adds or changes and the requirements it covers. The plan ends with the
definition of done, pre-filled from the project checklist. A requirement that no step covers is a planning
error, not an implementation detail.

The plan is committed to the branch. It is a working document: checkboxes are ticked during implementation
and deviations from the plan are recorded in it, never applied silently.

### 4. Implement

Work through the plan in order. For each step: implement, test at the scope the step names, tick the box,
commit with the issue number in the message. When reality disagrees with the plan, record the deviation in
the plan's *Deviations* section and, if it changes what is being built, update the spec in the same commit.

Before marking the PR ready for review:

- the definition of done in the plan is complete;
- the spec's status is *Implemented* and the plan's status is *Done*;
- ADRs created for this change are *Accepted*;
- the PR body follows `.github/PULL_REQUEST_TEMPLATE.md` and links issue, spec, plan and ADRs;
- the PR carries the type label of its issue (`enhancement`, `bug` or `documentation`). The release notes are
  grouped by the labels of pull requests, not of issues.

A branch created from `origin/main` tracks `main`, so a plain `git push` would push to `main` and GitHub would
count the open PR as merged. Push a new branch under its own name once with `git push -u origin <branch>`.

### 5. Decide

A decision record is written whenever a choice is made that a later reader would otherwise have to
reverse-engineer: a structural choice (architecture), a modelling or business choice (domain), or a change
to how the team works (process). Records live in `doc/decisions/` as `NNNN-<slug>.md`, numbered in one
sequence regardless of kind, and are listed in `doc/decisions/README.md`.

An ADR is immutable once *Accepted*. A changed decision is a new ADR that supersedes the old one.
`doc/architecture.md` is the current overview; where it states a decision, it links to the ADR instead of
repeating the rationale.

### 6. Release

A release is cut by pushing a tag `vX.Y.Z` on `main`; a workflow checks, builds and publishes it
([ADR-0021](decisions/0021-releases-cut-by-version-tag.md)). The steps, including the check for unlabelled pull
requests before tagging, are in [RELEASING.md](RELEASING.md).

## Artifact lifecycle

| Artifact | Statuses | Owner of the transition |
|---|---|---|
| Spec | Draft → Reviewed → Implemented → Superseded | Reviewer sets *Reviewed*; implementer sets *Implemented* |
| Plan | In progress → Done | Implementer |
| ADR | Proposed → Accepted → Deprecated / Superseded by ADR-NNNN | Project lead accepts on merge |

Specs and plans are kept after the merge. They are the record of what was built and how, and they stay
findable through the issue number. A spec that a later change invalidates is marked *Superseded* with a
link to its successor rather than edited.

## Sizing: when to skip

The spec and plan exist to make review possible before code is written. A change whose review is trivially
possible from the diff alone does not need them:

- **Bug fixes without design impact** (`bug` without `needs-spec`): branch, fix, test, PR. The PR template
  still links the issue.
- **Chores** (`chore/` branches: dependency updates, tooling, refactors without behaviour change): same.
- Everything labelled `enhancement`: full chain.

When in doubt, write the spec. A short spec costs less than one review round of misunderstood code.

## Parameters

Tooling reads this table. Keep the format: one parameter per row, the value in backticks.

| Parameter | Value |
|---|---|
| Issue tracker | `github` |
| Base branch | `main` |
| Branch name | `<type>/<issue>-<slug>` where type is `feature`, `fix` or `chore` |
| Spec path | `doc/specs/<issue>-<slug>.md` |
| Spec template | `doc/specs/template.md` |
| Plan path | `doc/plans/<issue>-<slug>.md` |
| Plan template | `doc/plans/template.md` |
| Decision path | `doc/decisions/NNNN-<slug>.md` |
| Decision template | `doc/decisions/template.md` |
| Decision index | `doc/decisions/README.md` |
| Architecture record | `doc/architecture.md` |
| Agent guidelines | `AGENTS.md` |
| Spec required for labels | `enhancement`, `needs-spec` |
| Review venue | `draft-pr` |
| Commit suffix | `(#<issue>)` |

## Tooling

The process can be followed by hand; the skills only save typing and keep the artifacts consistent. They
are shipped as the `spec-driven` plugin from the organisation's marketplace
(`pontiussoftware/agent-skills`); see that repository's README for enabling it per project.

| Skill | Does |
|---|---|
| `/spec <issue>` | Creates the branch, derives the spec from the issue, commits it, and offers to open the draft PR. |
| `/plan <issue>` | Derives the plan from a *Reviewed* spec and commits it. |
| `/implement <issue>` | Executes the plan step by step, records deviations, and finishes with the definition of done and the PR body. |
| `/decide <title>` | Creates a decision record with the next number and adds it to the index. |
| `/process-init` | Sets up these folders, templates and GitHub forms in a repository that does not have them yet. |

The skills need the GitHub CLI (`gh`) authenticated for the repository, and they never push or open a PR
without asking first, unless the project's guidelines say otherwise.

## What this process deliberately does not do

- No separate approval step for plans: a plan is derived from a reviewed spec, and the PR review catches the
  rest.
- No estimation, sprint or milestone bookkeeping: GitHub labels and milestones remain available but are
  not part of the chain.
- No generated traceability matrix: the issue number in branch, file names, commits and PR is the index.
