# Plan: <Title of the change>

<!-- Copy to doc/plans/<issue>-<slug>.md. Written only from a spec whose status is Reviewed. -->

| | |
|---|---|
| **Issue** | #<issue> |
| **Spec** | `doc/specs/<issue>-<slug>.md` |
| **Status** | In progress <!-- In progress → Done --> |
| **Author / date** | <name>, <YYYY-MM-DD> |

## Approach

<!-- Three to five sentences: the order of work and why, what is built first to de-risk the rest, what is
reused. -->

## Steps

<!-- Ordered. Each step is one coherent, testable increment and names the requirements it covers. Tick
the boxes as you go; do not reorder silently (see Deviations). -->

### 1. <Step title> — covers R1

- [ ] <change> in `<file>`
- [ ] Test: `<TestClass>` / `<spec file>`
- [ ] Verify: `<test command at the narrowest useful scope>`

### 2. <Step title> — covers R2

- [ ]

## Requirement coverage

<!-- Every requirement of the spec appears here with at least one step. -->

| Requirement | Steps |
|---|---|
| R1 | 1 |
| R2 | 2 |

## Definition of done

<!-- Pre-filled from the project checklist in the plan template; remove the lines that do not apply and say why. -->

- [ ] All steps above ticked, all acceptance criteria of the spec confirmed
- [ ] Backend builds with JDK 21: `./gradlew :kiar-ingest:build` (runs `:kiar-ingest:test` where tests exist)
- [ ] Frontend: `npm run build` and `npm test` pass in `kiar-ui/`; `kiar-ui/dist` deleted afterwards
- [ ] Routes or DTOs changed → server running on port 7070, then `./gradlew generateOAS` and `./gradlew openApiGenerate` as two separate runs; `doc/oas.json` and `kiar-ui/openapi/` fully regenerated, never edited by hand
- [ ] Tables changed (`kiar-ingest/.../database/Schema.kt`) → existing SQLite databases still start, or the manual migration is described in the PR
- [ ] UI text changed → keys in both `kiar-ui/src/assets/i18n/en.json` and `de.json`; `npm run i18n:check` passes
- [ ] Invariants listed in the spec have a test that fails if they are broken
- [ ] Documentation this change invalidates (agent guidelines, architecture record, review policy) is updated in this PR
- [ ] Spec status set to *Implemented*; ADRs of this change set to *Accepted*; this plan set to *Done*
- [ ] PR body follows `.github/PULL_REQUEST_TEMPLATE.md`

## Deviations

<!-- Recorded during implementation, newest last. What was planned, what was done instead, why, and
whether the spec was updated. An empty section means the plan held. -->

| Date | Step | Deviation | Spec updated? |
|---|---|---|---|
