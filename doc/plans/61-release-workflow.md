# Plan: Release workflow: publish image, archives, oas.json and notes on a vX.Y.Z tag

| | |
|---|---|
| **Issue** | #61 |
| **Spec** | `doc/specs/61-release-workflow.md` |
| **Status** | In progress (step 5 after the merge) |
| **Author / date** | Ralph Gasser, 2026-12-21 |

## Approach

The moving-tag rule is the only real logic, so it is written first as a small script that can be tested locally
against scratch tag lists. The workflow is then built in two increments on the branch: first the gates (version
check, build with tests, image build, smoke test) together with the pull-request dry run, so that every push to the
pull request exercises them on a real runner; then the publishing steps, which the dry run skips. Negative cases
are tried with throwaway commits on the branch and reverted. The documentation comes last. A real release can only
happen after the merge, so A2, A3 and A5 are checked on the first tag `v1.6.0` and recorded in the plan afterwards.
Custodian's `release.yml` is the template for the step structure. When the pull request is finished, the spec is
set to *Implemented (A2, A3, A5 pending the first release)*, as Custodian did for its first tag. Step 5's results
then go into a small follow-up pull request that ticks the step and drops the note.

## Steps

### 1. Moving tags and release-note groups — covers R7, R8

- [x] `.github/scripts/moving-tags.sh <tag>`: reads the release tags (`git tag --list` filtered to `vX.Y.Z`),
  prints which of `X.Y`, `X` and `latest` the given tag may move (one per line), using `sort -V`.
- [x] `.github/release.yml`: categories *Features* (`enhancement`), *Fixes* (`bug`), *Documentation*
  (`documentation`), *Other changes* (`*`).
- [x] Test: run the script in a scratch repository with tags `v1.4.1 v1.5.0 v1.6.0 v2.0.0`, then for a new
  highest (`v2.0.1`), a patch of an older minor (`v1.6.1`: `1.6` and `1`), a patch of an older major line with a
  newer minor (`v1.5.1`: only `1.5`) (A7).
- [x] Verify: the expected lines for each case; `shellcheck` if available.
- [x] Result: with `v1.4.1 v1.5.0 v1.6.0 v2.0.0` (plus `v.1.3.0` and `v1.6.0-rc.1`, both ignored): `v2.0.1` → `2.0 2
  latest`; `v1.6.1` → `1.6 1`; `v1.5.1` → `1.5`; then `v1.10.0` → `1.10 1` and `v1.9.1` → `1.9` (numeric order).
  `v1.6` and a missing tag stop with a message. shellcheck isn't installed locally; the workflow runs it (step 2).
- [x] Found: GitHub groups generated notes by the labels of the pull requests, not of the issues they close, and
  21 of the 24 pull requests merged since `v1.4.1` had none. Agreed fix: their issues' type label (`enhancement`,
  `bug`, `documentation`) was copied onto them on 2026-12-21, and #69 got `enhancement`. #4 closes no issue and
  stays unlabelled (*Other changes*). Step 4 adds the labelling rule to `doc/process.md` and a pre-tag check to
  `doc/RELEASING.md`.

### 2. Workflow gates and pull-request dry run — covers R1, R2, R3, R4, R10, R12, R13

- [x] `.github/workflows/release.yml`:
  - triggers: `push.tags: ['v[0-9]+.[0-9]+.[0-9]+']`, `workflow_dispatch` with input `tag`, and `pull_request`
    on `paths: [.github/workflows/release.yml, .github/scripts/**, Dockerfile, docker/**]`;
  - `permissions: contents: write, packages: write`; `concurrency` per tag, not cancelling;
  - resolve the tag (push ref or input; none for a pull request), check out with `fetch-depth: 0`, check the
    format, that the commit is an ancestor of `origin/main`, and that `printVersion` equals the tag. In a dry run,
    the version is taken from `printVersion` as it is;
  - JDK 21 and Gradle setup; `./gradlew :kiar-ingest:build` with `-PkiarVersion`, `-PkiarCommit`,
    `-PkiarCommittedAt`;
  - `docker/build-push-action` with `load: true`, `push: false`, the three build arguments and a GitHub Actions
    build cache, then `docker/smoke-test.sh <image>`.
- [x] Action versions checked against their current major releases before pinning (2026-12-21): `checkout@v7`,
  `setup-java@v6`, `gradle/actions/setup-gradle@v6`, `setup-buildx-action@v4`, `build-push-action@v7`,
  `metadata-action@v6`, `login-action@v4`.
- [x] Test: the pull request's run passes (A1). ~~A throwaway commit with a failing backend test makes the run fail
  before the image build; a throwaway commit that breaks the entrypoint makes the smoke test fail. Both reverted.~~
  Dropped, see *Deviations*.
- [x] Verify: `gh run list --workflow release.yml`, `gh run view <id> --log-failed`; no package and no release
  exist (`gh api /orgs/pontiussoftware/packages/container/kiar-ingester` answers 404, `gh release list` is empty).
- [x] Result: the first dry run on #71 (run 50786345001) stopped at the new lint step: shellcheck found an unused
  loop variable and nine `A && pass || fail` checks in `docker/smoke-test.sh`, rewritten as `if … then … else`.
  The second (run 50786486794, 6½ minutes) passed as version `1.4.1-125-g845e2a33` (the pull request's merge
  commit): `:kiar-ingest:test`, the frontend, `distZip` and `distTar` ran, the image built, all 20 smoke-test
  checks passed. Afterwards the package API answered 404 and there was no release.

### 3. Publishing — covers R5, R6, R7, R8, R9, R10, R11

- [x] Steps that run only for a tag (push or manual), after the gates of step 2:
  - stamp `oas.json` with `jq` (`info.version`, `info.x-commit`) and collect `kiar-ingest-bin.zip` and `.tar`
    from the build of step 2;
  - GHCR login with `GITHUB_TOKEN`; `docker/metadata-action` with the exact tag plus the moving tags from step 1's
    script, and the labels `version`, `revision`, `source`;
  - push the already built image (`build-push-action` with `push: true`, served from the build cache);
  - `gh release create <tag> --verify-tag --title "KIAR Ingester X.Y.Z" --generate-notes --notes-start-tag
    <previous tag>` only if the release doesn't exist, then `gh release upload <tag> … --clobber`.
  - The previous tag is the next lower release by version (`sort -V`), so a patch of an older line gets notes
    since that line's last release. Checked locally against this repository's tags plus `v1.6.0`: `v1.6.0` →
    `v1.4.1`, `v1.4.1` → `v1.4.0`, `v1.2.0` (the oldest) → no start tag.
- [x] Test: in the pull request's run every publishing step shows as skipped. Collecting and stamping the assets
  publishes nothing, so it runs in the dry run too (`jq` isn't installed locally).
- [x] Verify: `gh run view` of the dry run, including the `jq '.info'` output of the stamped `oas.json`.
- [x] Result: in run 50786486794 the five publishing steps (image tags, metadata, GHCR login, image push, release)
  were skipped. The stamped `oas.json` had `"version": "1.4.1-125-g845e2a33"` and the full commit as `x-commit`;
  `kiar-ingest-bin.zip` (82 MB) and `.tar` (89 MB) were collected.

### 4. Documentation — covers R6, R14

- [x] `doc/RELEASING.md`: preconditions (on `main`, merged, green), `git tag vX.Y.Z && git push origin vX.Y.Z`,
  what the workflow checks and publishes, the moving-tag rule, repeating a release (re-run or manual run), what
  to do when a run fails half-way, and the one-time package visibility setting.
- [x] `doc/DOCKER.md`: *Versions* links `doc/RELEASING.md`; *Upgrading* says that migrations are described in the
  pull requests linked from the release notes.
- [x] `doc/process.md`: a short *Release* paragraph linking `doc/RELEASING.md`, and the rule that a pull request
  carries its issue's type label (`enhancement`, `bug` or `documentation`), which groups the release notes.
- [x] `doc/RELEASING.md`: before tagging, list the pull requests merged since the last release without a type label.
- [x] `doc/architecture.md` §8.10 mentions the release workflow; §9 mentions ADR-0021.
- [x] Verify (A8): links resolve; A6 by reading `release.yml`.
- [x] Result: `doc/RELEASING.md` is linked from `doc/DOCKER.md` (*Versions*), `doc/process.md` (*6. Release*) and
  `doc/architecture.md` (§8.10); the relative links resolve. Its pre-tag command, run against `v1.4.1`, lists only
  #4 of the 27 pull requests merged since. `release.yml` declares only `contents: write` and `packages: write`,
  uses no secret but `GITHUB_TOKEN`, and pins every action to a major version (A6). `doc/process.md` also says to
  push a new branch with `-u` under its own name (the cause of the second deviation).

### 5. First release after the merge — covers R1, R5, R6, R7, R8, R9, R11

- [ ] After the merge, on your go: tag `v1.6.0` on `main` and push it.
- [ ] Check A2 (release, notes since `v1.4.1`, three assets, stamped `oas.json`) and A3 (anonymous pull, moving
  tags on one digest, labels, `docker compose pull && up -d`). If the package is private, ask an organisation
  owner to make it public, then repeat the pull.
- [ ] Check A5 by re-running the workflow for `v1.6.0`.
- [ ] Record the results here, and the #62 checks (A8, A10) as done.

## Requirement coverage

| Requirement | Steps |
|---|---|
| R1 | 2, 5 |
| R2 | 2 |
| R3 | 2 |
| R4 | 2 |
| R5 | 3, 5 |
| R6 | 4, 5 |
| R7 | 1, 3, 5 |
| R8 | 1, 3, 5 |
| R9 | 3, 5 |
| R10 | 2, 3 |
| R11 | 3, 5 |
| R12 | 2 |
| R13 | 2 |
| R14 | 4 |

## Definition of done

- [ ] All steps above ticked, all acceptance criteria of the spec confirmed (A2, A3 and A5 after the merge, step 5)
- [x] Backend builds with JDK 21: `./gradlew :kiar-ingest:build` (here: in the workflow's dry run)
- [x] Invariants listed in the spec have a test that fails if they are broken (no agent attribution: checked by reading the workflow and the release text)
- [x] Documentation this change invalidates (agent guidelines, architecture record, review policy) is updated in this PR
- [ ] Spec status set to *Implemented*; ADR-0021 set to *Accepted*; this plan set to *Done* (spec *Implemented (A2, A3, A5 pending the first release)* and ADR-0021 *Accepted* in this PR; *Done* with step 5)
- [x] PR body follows `.github/PULL_REQUEST_TEMPLATE.md`

Removed from the template, because this change touches none of them: the frontend build and tests, regenerating
`doc/oas.json` and the client (no route or DTO changes), table changes, and UI text.

## Deviations

| Date | Step | Deviation | Spec updated? |
|---|---|---|---|
| 2026-12-21 | 1 | Release notes are grouped by pull-request labels only, and most merged pull requests had none. Agreed: copy the closing issue's type label onto the 21 unlabelled pull requests since `v1.4.1`, add the labelling rule to `doc/process.md` and a pre-tag check to `doc/RELEASING.md` (step 4). | Yes (R14) |
| 2026-12-21 | 2 | The branch tracked `main`, so plain pushes went to `main` and GitHub counted #69 and then #70 as merged. `main` thereby received step 1, the step 2 workflow and its timeout before any dry run; nothing was published. The branch now tracks itself. The first dry run comes with step 3's publishing steps in a new draft pull request, and checks the gates and the skipping together. | No |
| 2026-12-21 | 2 | #71 was merged right after its green dry run. The throwaway commits for a failing test and a broken entrypoint were dropped (agreed): the failing-test commit, pushed after the merge, was reverted and never reached `main`. That the build and the smoke test stop the run follows from the step order and `set -e`; the shellcheck failure of the first run showed a failing gate stopping it before the build. Step 4 and the statuses continue in a further pull request, and #61 was reopened. | No |
