# OPS-01 — Monolith skeleton

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | common, app, the six module shells |
| Status | Planned |
| Depends on | — |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-01 |

## 1. Goal

A developer builds and tests one Spring Boot application whose six module shells, boundary tests, error format, logs and
health probes are in place, so every later feature only adds code inside one module.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/livez` | public | — | `200 {"status":"UP"}` | `503` when down |
| GET | `/readyz` | public | — | `200 {"status":"UP"}` (database reachable) | `503` |
| any | an unknown path | public | — | — | `404 NOT_FOUND` as `ProblemDetail` |

## 3. Rules and acceptance criteria

- [ ] `backend/` builds with `./mvnw clean verify`; packages `common`, `app` and the six modules exist; one Flyway history
      per schema (`identity`, `content`, `forum`, `journal`, `notification`, `admin`), `search_path = public`;
      `ModuleBoundaryTest`, `ArchitectureTest` per module and `ModuleSqlBoundaryTest` pass and fail on a planted violation;
      `./mvnw clean verify -Dmodule=<m>` runs only that module's tests plus the boundary tests; `/livez`, `/readyz`; errors
      as `ProblemDetail` with `code`; JSON logs with a request id; JaCoCo report, domain + application coverage ≥ 80 %
- [ ] Spring Boot parent 3.5.x (EduMng's 3.5.16), Java 21, one Maven module `backend/` with the Maven wrapper; Spotless with
      `palantirJavaFormat` and `removeUnusedImports` (derived)
- [ ] Each module has `<Module>ModuleConfig` with its own `Flyway` bean: `schemas=<module>`, `createSchemas=true`,
      `locations=classpath:db/migration/<module>`, history table `<module>.flyway_schema_history`; the JDBC URL sets
      `currentSchema=public` (derived)
- [ ] The planted violations are test fixtures under `src/test/…/architecture/fixtures` (a class in `forum` importing an
      `identity` non-facade class; a SQL file naming another schema) checked by the rules' own tests, not by the build
      (derived)
- [ ] `-Dmodule=<m>` (also `common`, `app`) selects tests by package `com.edgefromzero.<m>.**` plus
      `com.edgefromzero.architecture.**`; no `-Dmodule` runs everything (derived)
- [ ] Integration tests (`*IT`, failsafe) extend `PostgresTestBase` (Testcontainers `postgres:16-alpine`, one container
      per JVM); without Docker they are **skipped** unless `-Dit.requireDocker=true`, which fails them instead (derived,
      plan decision 2)
- [ ] JaCoCo report on every `verify`; the 80 % gate over `**/domain/**` and `**/application/**` only with `-Pcoverage`
      (derived, plan decision 3)
- [ ] `ProblemDetail` for: validation (`400 VALIDATION_FAILED` with `errors[{field, message}]`), malformed body
      (`400 MALFORMED_REQUEST`), `401 UNAUTHENTICATED`, `403 FORBIDDEN`, `404 NOT_FOUND`, `405`, any `BusinessException`
      (its `ErrorCode`'s status and `code`), anything else `500 INTERNAL_ERROR` without a stack trace or message (derived)
- [ ] `common` provides a UTC `Clock` bean and `Ids.newId()` (UUID v7 written on the JDK, monotonic within a
      millisecond), with unit tests (derived)
- [ ] A unique-constraint violation is mapped by constraint name to a registered `ErrorCode` (a registry in `common.error`
      that modules fill), otherwise `409 CONFLICT` (derived from CODING_RULES)
- [ ] Every response carries `X-Request-Id` (taken from the request when it matches `[A-Za-z0-9-]{8,64}`, else a new UUID);
      every log line has `requestId` in MDC (derived)
- [ ] Security baseline: everything under `/api/**` authenticated except `/api/v1/public/**` and `/api/v1/auth/**`; `/livez`,
      `/readyz`, `/.well-known/jwks.json` public; stateless, CSRF off (bearer tokens; the refresh cookie is `SameSite=Lax`
      and its endpoints are POST); actuator on `management.server.port` (8181 locally) (derived)

## 4. Data and events

- Migrations `V202612070010__<module>_baseline.sql` in each `db/migration/<module>/`: `COMMENT ON SCHEMA <module> IS '…'`
  (proves the six histories).
- No tables, no events. DATABASE.md: §1 overview unchanged; note in §2.1 that the version is pre-assigned per spec.

## 5. Security

Error answers never contain a stack trace, an exception message of a non-business error, or personal data. Logs: JSON via
`logging.structured.format.console: ecs` (plan decision 30), no emails, IPs, tokens. Probes via
`management.endpoint.health.probes.add-additional-paths=true` (decision 31); `/readyz` includes the database.

## 6. Frontend

—

## 7. Result

