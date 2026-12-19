# ADR-0017: Authorize by three roles, scoped to the user's institution and participant

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | domain |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

KIAR serves several participants and institutions from one installation. Staff of one institution must not see or change another institution's jobs, images or templates. Operators need full access.

## Decision

A user has exactly one role (`api/model/user/Role.kt`):

- `ADMINISTRATOR`: everything, including configuration, mappings, Solr and users.
- `MANAGER`: their own institution's master data and images, object collections, job templates (read-only, redacted) and their own participant's jobs, including uploads, scheduling and job logs.
- `VIEWER`: the job dashboard (active and past jobs) and images, read-only. Viewers can't read job logs; the UI still offers them the log page (#59).

(`api/routes/Routing.kt`)

Every API route except login and the public OAI/SRU endpoints is wrapped in `authorized(roles…)` (`api/routes/RoleAuthorization.kt`). Non-administrators are additionally checked against their institution or participant (`requireInstitution`, `requireParticipant` in `utilities/extensions/AccessControl.kt`). Job templates are returned to non-administrators without mapping, deployment or connection details (#7).

## Consequences

**Positive**

- A simple model that is easy to explain to institutions.
- Tenant checks live in one place.

**Negative**

- Every new route needs both checks. A missing tenant check is a data leak (as #26 showed), so specs must state the authorization rule of each new route.
- There is no finer-grained permission (for example a manager without upload rights).

## Alternatives considered

- **Permission sets or ACLs**: rejected as more than the current users need.
