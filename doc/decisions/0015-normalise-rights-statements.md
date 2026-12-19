# ADR-0015: Normalise rights to rightsstatements.org and Creative Commons

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | domain |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

Re-users and aggregators such as EUROPEANA need machine-readable rights for every object. Source systems express rights as free text, in German and in local variants.

## Decision

The `RIGHTS` transformer (`ingester/processors/transformers/RightsTransformer.kt`) maps each document's rights value to a known statement from `RightStatement.DEFAULT` (`api/model/masterdata/RightStatement.kt`): rightsstatements.org (`InC`, `InC-EDU`, `CNE`, …) and Creative Commons and public-domain marks. It sets `_rights_` to the statement's short name, plus the long name (`_rights_long_`) and `_rights_url_`. It also knows a few German aliases used by specific participants (KIM.bl, AMBL).

- A document without a rights value gets `CNE` (Copyright Not Evaluated).
- A document with an unknown value is skipped and logged as a validation error.

The statements and their aliases stay in code (`RightStatement.DEFAULT` and `RightsTransformer`), not in a database table. The vocabulary is a fixed standard, new wordings are rare, and a change to how rights are published should be reviewed like code. `GET /api/masterdata/rightstatements` serves the list read-only.

## Consequences

**Positive**

- Every published object carries a standard rights URI, as EDM requires.
- Unknown rights are never published under a guessed licence.

**Negative**

- A new participant's wording needs a code change (an alias) or a mapping that produces a known short name.
- Defaulting to `CNE` publishes objects whose rights nobody stated.

## Alternatives considered

- **Aliases in a database table editable by administrators** (configuration as data, ADR-0006): rejected. It would add a table, an editor and an API for changes that are rare and should be reviewed.
- **Pass rights through as free text**: rejected, because it isn't machine-readable and is unusable for EDM.
- **Reject documents without rights**: not chosen, because it would withhold large parts of some exports. `CNE` states the uncertainty honestly.

*Found while writing this record:* in `RightStatement.DEFAULT`, the URLs of `CC0` (the Public Domain Mark URL) and `PDM` (the CC0 URL) are swapped, and `InC` is listed twice. This is a bug, fixed separately in #48. Also not yet implemented: for known values and aliases, the transformer leaves `_rights_` as delivered instead of setting the short name. Tracked in #48 as well.
