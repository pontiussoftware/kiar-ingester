# KIAR Ingester — agent guidelines

## Development process

Non-trivial changes follow the chain in [doc/process.md](doc/process.md):
issue → branch `<type>/<issue>-<slug>` from `main` → spec in `doc/specs/` reviewed in a draft PR → plan in
`doc/plans/` → implementation that records deviations → PR linking all of it. Decisions are recorded as ADRs in
[doc/decisions/](doc/decisions/README.md).

The `spec-driven` plugin (`/spec`, `/plan`, `/implement`, `/decide`) is enabled for this repository in
`.claude/settings.json`. Trust the folder once. If `/plugin` then lists the plugin as enabled but not installed,
run `claude plugin install spec-driven@pontius --scope project`.

## Project conventions

The architecture and its rationale are in [doc/architecture.md](doc/architecture.md). The rules that are
easy to get wrong:

- Build the backend with JDK 21: `./gradlew :kiar-ingest:build`.
- Never edit `doc/oas.json` or `kiar-ui/openapi/` by hand. With the server running on port 7070, regenerate
  them with `./gradlew generateOAS` and then `./gradlew openApiGenerate`, as two separate Gradle runs
  (architecture §8.7).
- UI text goes into both `kiar-ui/src/assets/i18n/en.json` and `de.json`, and enum values stay
  untranslated. Check with `npm run i18n:check` (architecture §8.8).
- `Schema.kt` only creates missing tables. Column changes need a migration described in the PR.
- The definition of done for every change is in [doc/plans/template.md](doc/plans/template.md).
- Do not mention coding agents in code comments, issues, pull requests or commit messages. That covers
  `Co-Authored-By` trailers, "Generated with …" footers and agent or model names.
