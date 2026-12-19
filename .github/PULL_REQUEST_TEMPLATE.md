## Summary

<!-- Two or three sentences: what changes for a user or operator, and the one thing a reviewer should
look at first. -->

## Traceability

- Closes #<issue>
- Spec: `doc/specs/<issue>-<slug>.md` <!-- or "none (bug fix / chore)" -->
- Plan: `doc/plans/<issue>-<slug>.md` <!-- or "none" -->
- Decisions: ADR-NNNN <!-- or "none" -->

## Checklist

- [ ] Definition of done in the plan is complete (or: no plan, and the diff is reviewable on its own)
- [ ] `./gradlew :kiar-ingest:build` (JDK 21) and, for frontend changes, `npm run build` / `npm test` in `kiar-ui/` pass
- [ ] Routes or DTOs changed → `doc/oas.json` and `kiar-ui/openapi/` fully regenerated (`generateOAS`, then `openApiGenerate`)
- [ ] Tables changed → existing SQLite databases still start, or the manual migration is described above
- [ ] UI text changed → `en.json` and `de.json` updated, `npm run i18n:check` passes; documentation updated
- [ ] Spec *Implemented*, plan *Done*, ADRs *Accepted*
