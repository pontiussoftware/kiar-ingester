# ADR-0016: Use server-side, in-memory sessions

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

The dashboard is a same-origin SPA (ADR-0003). Sessions must end when they are no longer valid: a password change ends the user's other sessions (#23), and a deactivated or deleted user must lose access at once (#30).

## Decision

After login, the server issues an opaque `SESSIONID` cookie (HttpOnly, SameSite=Lax, `Secure` configurable, no Max-Age). The session data is kept server-side in a Caffeine cache with a 30-minute idle timeout and at most 10 000 entries (`Application.kt`, `utilities/CaffeineSessionStorage.kt`). Every request re-checks the user against the database (`RoleAuthorization`).

## Consequences

**Positive**

- Sessions can be revoked at once, and the cookie leaks nothing.
- No token-signing keys to manage.

**Negative**

- A restart logs everyone out, and a second instance can't share sessions (architecture §11).

## Alternatives considered

- **JWT access tokens**: rejected, because they can't be revoked without a server-side list, which brings back the state.
- **A persistent session store in SQLite**: deferred. It is worth doing if restarts during working hours become a nuisance.
