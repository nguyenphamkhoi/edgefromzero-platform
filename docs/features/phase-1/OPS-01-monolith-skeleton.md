# OPS-01 — Monolith skeleton

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | common, app, the six module shells |
| Status | Done |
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

**Slice A1 (common + app; A2 completes the feature).** `backend/` holds the Maven project (Spring Boot parent 3.5.16,
Java 21) and the wrapper (Maven 3.9.11). Spotless (`palantirJavaFormat`, `removeUnusedImports`, 3.10.3) runs `check` in
`verify`. Surefire runs `*Test`, failsafe runs `*IT` and passes `-Dit.requireDocker` (default `false`). JaCoCo writes its
report on every `verify` (one `jacoco.exec`, appended by both plugins); `-Pcoverage` adds the line-coverage gate
(`coverage.minimum` 0.80) over `**/domain/**` and `**/application/**`.

- `common.error`: `ErrorCode`, `CommonErrorCode`, `BusinessException`, `Problems` (RFC 7807 with `code`),
  `ProblemResponseWriter` (for security filters), `UniqueConstraintErrors` (registry modules fill; an unregistered unique
  violation gives `409 CONFLICT`), `GlobalExceptionHandler` (all codes of section 3, `errors[{field, message}]`, `Allow`
  on 405, a 500 answers without message or stack trace). `common.web.RequestIdFilter` (`X-Request-Id`, MDC `requestId`),
  `common.time.ClockConfig` (UTC `Clock`), `common.id.Ids` (UUID v7, monotonic also when the clock goes back).
- `app`: `PlatformApplication`, `SecurityConfig` (stateless, CSRF off, `/api/**` authenticated except
  `/api/v1/public/**` and `/api/v1/auth/**`, 401 and 403 as problem documents). No token authentication yet (identity).
- `application.yml`: datasource from `PLATFORM_DB_URL`, `PLATFORM_DB_USER`, `PLATFORM_DB_PASSWORD` (`currentSchema=public`),
  `ddl-auto: validate`, ECS JSON logs, probes on the main port (`add-additional-paths`), readiness includes `db`, actuator
  on `management.server.port` (8181, `PLATFORM_MANAGEMENT_PORT`) exposing `health,info`.
- Tests: `IdsTest`, `RequestIdFilterTest`, `UniqueConstraintErrorsTest`, `ErrorHandlingTest` (web layer: every error
  case, 401, 403, request id), `HealthProbesIT` on `PostgresTestBase` (skipped without Docker).

Checks (home Mac, no Docker): `./mvnw clean verify` 24 unit tests green, 4 `HealthProbesIT` skipped (Testcontainers);
`-Pcoverage` builds (no domain or application class yet, so the gate has nothing to measure); with
`-Dit.requireDocker=true` the `IT` fails as intended; `spotless:check` green. Not run: `/livez` and `/readyz` against a
real database, the management port, JSON log output of a running app (`Done (unverified: Testcontainers)`).

Deviations: the datasource variables have no secret defaults (empty user and password; OPS-04's `application-local.yml`
supplies local values); `mvc.problemdetails` is off because `GlobalExceptionHandler` builds every document; extra codes
`METHOD_NOT_ALLOWED` and `UNSUPPORTED_MEDIA_TYPE` (415) beyond the spec's list.

**Slice A2 (module shells, boundary tests, `-Dmodule`).** Six module shells (`identity content forum journal
notification admin`), each with `<Module>ModuleConfig` (a `Flyway` bean built by `common.db.ModuleFlyway`: schema,
`createSchemas`, `db/migration/<module>`, history table `<module>.flyway_schema_history`, `initMethod = "migrate"`) and an
empty `facade` package; `spring.flyway.enabled=false`; baselines `V202612070010__<module>_baseline.sql`
(`COMMENT ON SCHEMA`). ArchUnit 1.5.1 (in ARCHITECTURE section 2; pinned in `pom.xml`, Boot does not manage it, test scope).
Tests in `com.edgefromzero.architecture`: `ModuleBoundaryTest` (B2 for every module pair, B5), `ArchitectureTest` (B6, run
once per module: domain imports no Spring Web, Hibernate, messaging or `common.event`/`common.outbox`; domain depends on
no api, application or infrastructure; application not on api), `ModuleSqlBoundaryTest` (B1, B3: SQL files and Java string
literals name only the module's own schema). The rules live in `BoundaryRules` and take a root package, so each is also
run on `fixtures/violating` (planted: forum uses an identity non-facade class, domain uses Spring Web and application,
application uses api, common uses a module, a module uses app) and must fail, and on `fixtures/clean` and must pass. The
SQL fixtures (a forum migration naming `identity`, a forum Java literal naming `journal`) are in
`src/test/resources/architecture/fixtures/sql`. `pom.xml` profile `module` (active with `-Dmodule=<m>`) limits surefire and
failsafe to `com/edgefromzero/<m>/**` plus `com/edgefromzero/architecture/**`. `ModuleFlywayIT` checks the six histories,
no table in `public` and `search_path = public`.

**Summary of OPS-01 (A1 + A2).** Files: `backend/` (Maven project and wrapper, `common`, `app`, six module shells, six
baseline migrations, `application.yml`, tests above), DATABASE.md section 2.1 note. Migrations: six
`V202612070010__<module>_baseline.sql`. Commands (home Mac, no Docker): `./mvnw clean verify` 44 unit tests green, 7 IT
skipped (Testcontainers); `./mvnw clean verify -Dmodule=forum` runs only the 20 architecture tests (green, no IT);
`spotless:apply` then `spotless:check` green. Deviations (A2): SQL fixtures are test resources, not under `src/test/java`
(spotless and the compiler would touch them); the B6 domain ban list names `common.event` and `common.outbox` packages
before OPS-02 creates them; a `facade` package holds only a `package-info` until a module needs a facade (no shape rule for
facades yet). Not run: all `*IT` (`HealthProbesIT`, `ModuleFlywayIT`: `/livez`, `/readyz`, the six Flyway histories against
real PostgreSQL, management port, JSON logs of a running app): `Done (unverified: Testcontainers)`; `-Pcoverage` gate has no
domain or application class to measure.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
