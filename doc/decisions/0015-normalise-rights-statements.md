# ADR-0015: Normalise rights to rightsstatements.org and Creative Commons

| | |
|---|---|
| **Status** | Proposed |
| **Kind** | domain |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

Re-users and aggregators such as Europeana need machine-readable rights for every object. Source systems express rights as free text, in German and in local variants.

## Decision

The `RIGHTS` transformer (`ingester/processors/transformers/RightsTransformer.kt`) maps each document's rights value to a known statement from `RightStatement.DEFAULT` (`api/model/masterdata/RightStatement.kt`): rightsstatements.org (`InC`, `InC-EDU`, `CNE`, …) and Creative Commons and public-domain marks. It sets `_rights_` (short name), the long name and `_rights_url_`. It also knows a few German aliases used by specific participants (KIM.bl, AMBL).

- A document without a rights value gets `CNE` (Copyright Not Evaluated).
- A document with an unknown value is skipped and logged as a validation error.

## Consequences

**Positive**

- Every published object carries a standard rights URI, as EDM requires.
- Unknown rights are never published under a guessed licence.

**Negative**

- Aliases are hard-coded: a new participant's wording needs a code change or a mapping that produces a known short name.
- Defaulting to `CNE` publishes objects whose rights nobody stated.

## Alternatives considered

- **Pass rights through as free text**: rejected, because it isn't machine-readable and is unusable for EDM.
- **Reject documents without rights**: not chosen, because it would withhold large parts of some exports. `CNE` states the uncertainty honestly.

*To confirm:* the statements and the aliases are hard-coded in Kotlin (`RightStatement.DEFAULT`, the `init` block of `RightsTransformer`) and are only served read-only through `GET /api/masterdata/rightstatements`. Should the aliases move into a database table that administrators can edit, like the rest of the configuration (ADR-0006)? Or should they stay in code, because new wordings are rare and a change should be reviewed?

*Found while writing this record:* in `RightStatement.DEFAULT`, the URLs of `CC0` (the Public Domain Mark URL) and `PDM` (the CC0 URL) are swapped, and `InC` is listed twice. This is a bug, fixed separately in #48.
