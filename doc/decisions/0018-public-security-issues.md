# ADR-0018: File security fixes as public issues with minimal detail

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | process |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

The repository `pontiussoftware/kiar-ingester` is public. A security review in 2026-12 produced a series of fixes (#5–#13, #23–#30). Private GitHub security advisories would hide them, but they also take them out of the normal issue → branch → PR flow, and the project lead was the only reviewer.

The project lead decided this on 2026-12-18.

## Decision

We file security fixes as ordinary public issues and PRs (label `bug`), with minimal detail: what is changed and where, but no reproduction steps or exploit description. Deployments are updated promptly after the merge.

## Consequences

**Positive**

- Security fixes follow the same process and traceability as every other change.

**Negative**

- The issue title reveals that a weakness existed until the fix is deployed. Deploy soon after the merge.
- Issue and PR texts must be reviewed for detail that helps an attacker.

## Alternatives considered

- **GitHub private security advisories**: not chosen for the current maintenance mode. Reconsider when there are external reporters or several deployments operated by others.
