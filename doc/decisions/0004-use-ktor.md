# ADR-0004: Use Ktor as the HTTP server framework

| | |
|---|---|
| **Status** | Accepted |
| **Kind** | architecture |
| **Date** | 2026-12-18 |
| **Origin** | backfilled (#46) |
| **Deciders** | Ralph Gasser |

## Context

The API was built on Javalin until 2026-09, with annotation-based OpenAPI generation (kapt). Commits 90dcc3c and 1be3fba (PR #4) replaced it with Ktor 3.5 as a one-to-one port of all 65 handlers, keeping the same paths, status codes, JSON shapes and operation IDs. The rest of the backend already used Kotlin coroutines (the ingest pipeline is a `Flow`, ADR-0007) and kotlinx.serialization. There was no specific problem with Javalin. The deciding factor was that Ktor is the HTTP framework of the Kotlin ecosystem itself (JetBrains, coroutines, kotlinx.serialization), so it integrates better with the rest of the backend.

## Decision

We use Ktor (Netty engine) as the HTTP framework. Handlers are `suspend` functions on `ApplicationCall` that run blocking work on `Dispatchers.IO` (`api/routes/Routing.kt`). Authorization is a route-scoped plugin (`api/routes/RoleAuthorization.kt`). OpenAPI descriptions are attached at runtime with the `describe {}` DSL (`api/openapi/`), not through annotation processing. `OaiServer` and `SruServer` don't depend on the HTTP framework.

## Consequences

**Positive**

- Coroutine-native request handling with kotlinx.serialization, consistent with the rest of the code. kapt is no longer needed.
- The OpenAPI document is produced by the running server (ADR-0012).

**Negative**

- Ktor's runtime OpenAPI output needs our own schema inference (`KiarSchemaInference`) to stay compatible with the client generator.
- Ktor plugins (sessions, CORS, status pages) are configured by hand, where Javalin gave more by default.

## Alternatives considered

- **Stay on Javalin**: workable, but rejected. Javalin is a Java-first framework with Kotlin support, and its OpenAPI generation needed kapt.
- **Spring Boot**: not chosen. It is a heavier framework and programming model than a single-process service needs.
