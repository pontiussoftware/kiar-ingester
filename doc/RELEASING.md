# Releasing KIAR Ingester

A release is cut by pushing a tag `vX.Y.Z` on `main` ([ADR-0021](decisions/0021-releases-cut-by-version-tag.md)). The
workflow `.github/workflows/release.yml` then checks, builds and publishes it. Nothing else publishes artefacts, and
nothing is published by hand.

## Before tagging

1. Everything that belongs in the release is merged into `main`, and the last pull request that touched the release
   path (`.github/workflows/release.yml`, `.github/scripts/`, `Dockerfile`, `docker/`) had a green dry run.
2. Choose the version by [semantic versioning](https://semver.org): `X` for changes an operator must act on (a
   manual migration, a changed configuration file, a changed API), `Y` for features, `Z` for fixes only.
3. List the pull requests merged since the last release that have no type label. The release notes are grouped by
   pull-request labels, so these would end up under *Other changes*:

   ```bash
   since="$(git log -1 --format=%cI "$(git describe --tags --abbrev=0 --match 'v[0-9]*' origin/main)")"
   gh pr list --state merged --base main --limit 200 \
     --search "merged:>${since} -label:enhancement -label:bug -label:documentation"
   ```

   Give each the type label of the issue it closes (`enhancement`, `bug` or `documentation`), as
   [doc/process.md](process.md) asks. A pull request that closes no issue may stay unlabelled.
4. Pull requests that change existing tables describe the manual migration. The release notes link them, so check
   that the description is there.

## Tagging

```bash
git switch main && git pull
git tag v1.6.0
git push origin v1.6.0
```

Only a tag of the form `vX.Y.Z` (digits only) starts the workflow. Pre-release tags such as `v1.6.0-rc.1` are not
releases.

## What the workflow does

In this order, stopping at the first failure. Nothing is published before the last gate has passed.

| Step | Checks or produces |
|---|---|
| Tag | The tag matches `vX.Y.Z`, its commit is on `main`, and `./gradlew -q printVersion` on it says exactly `X.Y.Z`. A dirty tree or a second tag on the same commit fails here. |
| Lint | `shellcheck` over `.github/scripts/*.sh` and `docker/*.sh`. |
| Build | `./gradlew :kiar-ingest:build` with the tag's version, commit and commit time: backend, frontend, tests, distribution archives. |
| Image | The image is built from the `Dockerfile` for `linux/amd64`, with the same three values as build arguments, and must pass `docker/smoke-test.sh`. |
| Assets | `kiar-ingest-bin.zip`, `kiar-ingest-bin.tar`, and `doc/oas.json` with `info.version` and `info.x-commit` stamped in. |
| Image push | `ghcr.io/pontiussoftware/kiar-ingester:X.Y.Z` plus the moving tags (below), with the labels `org.opencontainers.image.version`, `.revision` and `.source`. |
| Release | The GitHub release `vX.Y.Z`, titled *KIAR Ingester X.Y.Z*, with notes generated from the pull requests merged since the previous release, grouped by `.github/release.yml`. The three assets are attached. |

Follow the run under *Actions → Release*, or with `gh run watch`.

### Moving tags

`X.Y`, `X` and `latest` each point to the highest release in their scope (`.github/scripts/moving-tags.sh`):

| Releases so far | New tag | Moves |
|---|---|---|
| `v1.6.0` | `v1.6.1` | `1.6`, `1`, `latest` |
| `v1.6.0`, `v2.0.0` | `v1.6.1` | `1.6`, `1` |
| `v1.5.0`, `v1.6.0` | `v1.5.1` | `1.5` |

A patch for an older line never takes over `latest`.

## Repeating a release

If a run fails after the gates (a registry hiccup, for example), re-run it under *Actions*, or start it by hand for the
existing tag:

```bash
gh workflow run release.yml -f tag=v1.6.0
```

A repeated run builds and checks again, pushes the image tags again, and replaces the release assets. An existing
release keeps its notes, including edits made to them by hand.

A run that failed *before* publishing has published nothing. Fix the cause on `main`, delete the tag and tag the
fixed commit, or tag the next patch version:

```bash
git push origin :refs/tags/v1.6.0 && git tag -d v1.6.0
```

Never move a tag that has already been published: operators may have pulled its image.

## Package visibility (once)

The container package is public, like the repository, so that operators can pull without logging in. A package
created by a workflow may start private. If `docker pull ghcr.io/pontiussoftware/kiar-ingester:X.Y.Z` asks for a login
after the first release, an organisation owner sets the package to public once: *Packages → kiar-ingester → Package
settings → Change visibility*.
