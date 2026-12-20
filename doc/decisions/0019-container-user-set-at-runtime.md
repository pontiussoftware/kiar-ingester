# ADR-0019: The container runs as a user set at runtime with --user

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | architecture |
| **Date** | 2026-12-19 |
| **Origin** | #62 / `doc/specs/62-published-docker-image.md` |
| **Deciders** | Ralph Gasser |

## Context

KIAR reads and writes host folders mapped into the container: the configuration, the SQLite database, the ingest
folder, the logs and the image deployment targets that web servers serve from. Files it creates there must belong to
whoever owns those folders on the host. Otherwise the web servers, backups or the operator can't use them, or KIAR
can't write at all.

Until now, the owner was fixed when the image was built: the `KIAR_UID`/`KIAR_GID` build arguments created the user
`kiar`. That only works while every operator builds the image themselves. Once the image is published (#61), everyone
who pulls it gets the same baked-in UID.

## Decision

The operator sets the container's user when starting it, with `docker run --user UID:GID` or `user:` in compose. The
image:

- runs under any numeric UID/GID, including one without an `/etc/passwd` entry, and never as root;
- has the non-root default user 1000:1000 for a bare `docker run`. This matches the folders of existing
  installations, which the former build arguments created with UID 1000 by default;
- never changes the ownership or permissions of mapped folders;
- checks at start-up that the folders it must write to are writable, and stops with a message naming the folder and
  the UID:GID it runs as.

## Consequences

**Positive**

- One published image serves every host, whatever the owner of its folders.
- The container never runs as root, not even briefly, and never touches the ownership of host folders.
- It works unchanged under rootless Docker, Podman and orchestrators that assign arbitrary UIDs.

**Negative**

- The operator must make the host folders writable for the chosen UID/GID before the first start. The start-up check
  and `doc/DOCKER.md` make this visible, but don't do it for them.
- The image can't rely on a named user or a home directory, so `HOME` points at a world-writable folder.

## Alternatives considered

- **Start as root, set the user from `PUID`/`PGID`, change ownership of the folders, then drop privileges (`gosu`), as
  linuxserver.io images do** — rejected. The container starts as root and may change ownership of host folders,
  including large shared media folders.
- **A fixed UID baked into the image (1000)** — rejected. It forces every operator to change the ownership of their
  host folders to that UID.
- **Keep `KIAR_UID`/`KIAR_GID` as build arguments** — rejected. A published image can't carry each operator's IDs.
