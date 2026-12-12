# EdgeFromZero platform — Coding rules

A blog, a community forum and a private trading journal: one Java 21 + Spring Boot 3.5 modular monolith and one React +
TypeScript SPA.

**Before any task:** read `docs/ARCHITECTURE.md`, the tables involved in `docs/DATABASE.md`, the feature in
`docs/FEATURES.md` and its spec in `docs/features/phase-<n>/`. Use the terms of `docs/GLOSSARY.md` in
code, documents and UI. Where a request conflicts with these documents: in a `/build-phase` run take the option closest to
them and record it as a deviation; otherwise ask.

## Workflow

Each phase runs in lite mode (`docs/features/README.md` §7): plan, build each feature, close, merge. No feature starts
without a spec, and the status in the spec, the phase plan and `docs/FEATURES.md` is kept up to date.

1. Restate the feature ID and its acceptance criteria. State the assumptions the work rests on.
2. Build in this order: migration → domain → application → api → events → tests → frontend. Domain and application logic
   gets its tests in the same step; endpoints get the five cases of the testing rules.
3. Run the relevant build and tests before saying a task is done; report what ran and the result. A check that fails for a
   reason that is not obvious: first a fast check that fails on exactly that problem, then the fix.
4. Keep changes scoped: every changed line traces to the spec. The least code that meets the criteria: no options,
   extension points or abstractions beyond what these rules ask for until a second use needs them. No drive-by refactors;
   list suggestions at the end.
5. Update `docs/` in the same change (DATABASE.md per migration, ARCHITECTURE §6.4 per event, an ADR per new decision,
   LOCAL_DEVELOPMENT.md and `deploy/prod/.env.example` per variable, WAITING_ON_USER.md per thing that waits on the owner),
   and fill the spec's Result.
6. Shared catalogs, when features are built in parallel worktrees: a worker edits only its own rows of ARCHITECTURE §6.4
   and §11 (the phase plan writes the planned rows), only its own tables' rows of DATABASE, and adds one line per new
   code to `errorMessages.ts`; anything else shared goes into its spec under "Docs to apply" for the orchestrator.
   `frontend/src/shared/types/api.ts` is never merged by hand: `sh scripts/gen-api.sh` regenerates it after each merge.

## Commands

Created by Phase 1 (OPS-01, OPS-03, OPS-04); `docs/LOCAL_DEVELOPMENT.md` has every option and the troubleshooting.

```bash
docker compose -f deploy/compose.yml up -d --wait          # postgres + mailpit
(cd backend && ./mvnw spring-boot:run)                     # the app, local profile
(cd backend && ./mvnw clean verify -Dmodule=forum)         # one module's tests + the boundary tests
(cd backend && ./mvnw clean verify)                        # everything (once per phase close, and in CI)
(cd backend && ./mvnw spotless:apply && ./mvnw spotless:check)
sh scripts/gen-api.sh                                      # OpenAPI document → frontend/src/shared/types/api.ts
cd frontend && corepack pnpm dev | test | lint | typecheck | format:check | build
```

## Module boundaries (hard)

- A module owns one schema; every SQL statement and `@Table` names it (`forum.threads`). Never read or write another
  module's schema.
- Another module is reached only through `com.edgefromzero.<other>.facade` (interfaces and records), for a read that needs an
  immediate answer. Never its entities, repositories or application services.
- A change in one module that changes another goes through an event: `OutboxPublisher` in the same transaction as the
  business change; the subscriber (`@EventSubscriber`) checks its inbox first and is idempotent. Never one transaction over
  two modules' tables.
- Data of another module shown on a page is fetched through its facade in one batched call per page, never per row.
- Event types `<module>.<aggregate>.<past-tense-verb>` (two fixed exceptions, checked by `ModuleSqlBoundaryTest`:
  `identity.export.ready`, `journal.weekly-review.due`); a payload holds ids and the facts subscribers need; a breaking
  change raises `version`; every event has a row in ARCHITECTURE §6.4.
- `common` holds no business logic and depends on no module; no module depends on `app`.
- Package by feature: `<feature>/{api,application,domain,infrastructure}`; `domain` imports no Spring Web, JPA
  implementation or event infrastructure.
- The journal's data leaves the journal module only through the owner's requests, the owner's data export and the
  anonymised shared projection (ADR 0024).

## Backend

- Java 21: records for requests, responses, events and value objects; `sealed` for result types; `var` only when the type
  is obvious. No Lombok: constructor injection with explicit constructors.
- Controllers are thin: validate, call one application method, map the result by hand into a response record (no
  MapStruct, Phase 2 decision 6). Never expose an entity.
- The OpenAPI document marks every record component `required` (`common.openapi.RequiredRecordComponents`) unless it
  may be null or absent: annotate such a component `@Nullable` (`org.springframework.lang.Nullable`), or leave it out of
  the JSON with `@JsonInclude(NON_NULL)`. A primitive is always required.
- `@Transactional` only on application methods; reads `readOnly = true`. Bean Validation on requests; business rules in the
  domain; state changes through aggregate methods that enforce the allowed transitions.
- Errors: `BusinessException` subclasses with an `ErrorCode`, rendered as RFC 7807 `ProblemDetail` with `code`. Never a 500
  for a business rule; a unique-constraint violation is translated by its name into the same business error. An
  `ErrorCode` enum is `public`: the OpenAPI enum `ErrorCodeValue` collects every public one, so the frontend's typed
  `errorMessages.ts` fails `typecheck` when a code has no message.
- Money and prices `BigDecimal` (`NUMERIC` in the database), never `double`; R-multiples with 4 decimals, `HALF_UP`.
- Time: inject `Clock`, never `Instant.now()`; store `Instant` in UTC; show in the member's time zone.
- IDs: UUID v7 generated in the application; human-facing numbers from a sequence.
- Lists are paginated (at most 100 per page) and free of N+1 queries (fetch joins, projections, batched facade calls).
  A page answers `{items, page, size, total}`: `page` counts from 0, `size` 1–100 (a smaller cap or another default where
  the spec says so), `total` the number of matching rows; a value out of range is `400 VALIDATION_FAILED`.
- Flyway only, `ddl-auto: validate`; never edit an applied migration; breaking changes through expand–contract, so the
  previous image still runs on the new schema (rollback).
- An outside call (SMTP, the OCR process) never runs inside a transaction others wait on: write a row with the business
  change, let a job do the call between two short transactions.
- Anything that needs an account, money or a secret is a port with a fake or local adapter selected by configuration.
- Logging: SLF4J, JSON, no personal data (emails, IPs, tokens, journal content). Config via `application.yml` and
  environment variables; no URL, secret or credential in code.
- Scheduled jobs: `@Scheduled` + `@SchedulerLock(name = "<module>.<job>")`, idempotent, batched, cron from a setting that
  tests disable; never called from inside their own class.
- Controllers avoid generic method names (`list`, `get`, `revoke`): springdoc turns the method name into the operation id
  and renames a clash (`list_1`), which renames the generated frontend function. Name them for the use case
  (`listMySessions`); `OpenApiDocumentIT` fails on an operation id ending in `_<n>`.
- A single-use link in an email puts its token in the URL fragment (`/verify-email#token=…`); the SPA page reads it and
  POSTs it, so it never reaches a server log or a `Referer`.
- A step that must be recorded in the audit log but runs outside a transaction (a counter that has to survive a refused
  login) gets its own small `@Transactional` service, as `RecoveryCodeAudit` does, instead of making the whole method
  transactional.
- One lock order inside a module: the administrator rows (`RoleStore.lockAdministratorRows()`), then the account row. A
  role change, `RequestDeletion`, `ExecuteDeletion` and the bootstrap follow it, so two of them cannot deadlock.

## Security

- Every endpoint is authenticated unless under `/api/v1/public/**` or `/api/v1/auth/**` (plus `/livez`, `/readyz`, the
  JWKS). Actuator only on the management port; API docs only locally.
- Authorize by permission on application methods (`@PreAuthorize("hasAuthority('POST_PUBLISH')")`), never by role names;
  staff permissions require a token with `mfa: true`.
- Always a data-level check, with a test that another member gets `404`: own journal rows, own notifications, own
  drafts, edit windows.
- Rich text only through `HtmlSanitizer` on write and `RichTextView` on read (ADR 0009); every other text is rendered as
  plain text.
- Secrets stored only as hashes (BCrypt for passwords and recovery codes, SHA-256 for random tokens) or encrypted (TOTP
  secrets); records holding a raw secret hide it in `toString()`; an event carrying a link with a token is sensitive.
- Anonymous endpoints that touch accounts give one answer for every refusal and spend one BCrypt check even with nothing
  to check. Attempt limits count before the check (ADR 0006); `429` with `Retry-After`.
- Uploads only through `FileStorage` with the module's key prefix, re-encoded images, size and quota checks (ADR 0010).
- Sensitive actions write an audit event (ARCHITECTURE §7.3).
- The content rules below are enforced in code where they can be: queries, the sanitizer, the slug rules.

## Testing

- Every feature ships with tests; domain + application coverage ≥ 80 % (JaCoCo).
- Unit tests for domain logic without Spring; integration tests with Testcontainers PostgreSQL (`PostgresTestBase`), never
  H2.
- Each endpoint: success, validation error, forbidden (or another member's row → 404), not found, business-rule conflict.
- Events: the outbox row is written in the business transaction; delivering the same event twice has no extra effect.
- Concurrency-critical code (refresh rotation, attempt counters, the one accepted answer) has a multi-thread test.
- Mock only boundaries (clock, mail, OAuth provider, captcha, chart reader, another module's facade when the test is about
  this module), never your own classes.
- Integration tests share one database (one container per JVM, cached contexts): assert only on rows the test created
  (by its own ids, handles or a unique prefix), never on table counts, a whole table or "the only row".
- Test names: backend `methodOrBehaviour_condition_expectedResult`; frontend `describe('<unit>')` with
  `it('<behaviour> when <condition>')`. Arrange / Act / Assert.
- Run `clean` before reporting a backend result (`./mvnw clean verify …`).
- `@SpringBootTest` outside `com.edgefromzero.app` names the application: `@SpringBootTest(classes =
  PlatformApplication.class, …)`; with `classes` given a nested `@TestConfiguration` is no longer picked up, so `@Import` it.
- A web-slice test (`@WebMvcTest(controllers = …)`) names its controllers and imports `SecurityConfig` together with
  `common.web.WebSliceSecurityTestConfig`, or every controller of the app joins the slice.
- Integration tests take every time from the application's `Clock` (or `Instant.now()` of the JVM), never from PostgreSQL's
  `now()`: the Docker VM's clock runs 1–2 seconds away from the JVM's on Windows. Bounds on a duration leave a second of
  room. Tests that read POSIX file modes skip where the file system has none.
- `PostgresTestBase` starts one container per JVM with `max_connections=500`: every cached Spring context holds its own
  connection pools, and the default 100 run out in a full `clean verify`.
- Integration tests of one cached Spring context share one request rate limiter and one client IP (127.0.0.1), so the
  test `application.properties` gives it a budget no class reaches (`platform.ratelimit.*`); only `RateLimitIT` sets a
  small one. Never set a per-class budget in another test: it also splits the context cache.

## Frontend

- TypeScript strict, no `any`. Feature folders `features/<feature>/{api.ts,types.ts,schemas.ts,components/,pages/}`.
- Server state only through TanStack Query hooks in `api.ts` with a key factory; components never call axios; invalidate
  related keys after a mutation.
- Client state in Zustand; the access token in memory only, never in `localStorage` or `sessionStorage`.
- Forms with react-hook-form + zod (`z.infer` for types); `noValidate` on forms so zod's messages show.
- Form validation uses `shared/forms/zodResolver.ts`, not `@hookform/resolvers` (not approved, WAITING_ON_USER A7).
- Vitest runs with `testTimeout: 15000` (`vite.config.ts`); a test that still fails with that 15 s timeout under parallel
  load is run again once before it counts as a failure.
- Generated API types only (`sh scripts/gen-api.sh`); a feature's `types.ts` aliases them.
- Every route group is a lazy chunk; the public chunk never imports admin, journal or editor code (the bundle check fails
  the build). Each route sets its title with `usePageTitle`.
- Gate routes, menus and buttons with `<Can perm>`; the backend is the real check. API error codes map to English
  messages in one file; never show a stack trace.
- YouTube only through `YouTubeLite`; server HTML only through `RichTextView`.
- Accessibility: labels, keyboard use and focus on every form and dialog.

## Git and delivery

- Branches: a phase `feat/phase-<n>/build`; a feature alone `feat/<FEATURE-ID>-<short-name>`; a fix of a feature of phase n
  `fix/phase-<n>/<FEATURE-ID>-<short-name>`; other work `fix/<name>`, `chore/<name>`, `docs/<name>`.
- Conventional commits, subject `<type>(<scope>): <summary>`, types `feat fix docs chore refactor test build ci perf style
  revert`, scopes `identity content forum journal notification admin platform frontend deploy ci`; a feature commit starts
  with its ID: `feat(forum): FRM-07 accepted answer`. The `commit-msg` hook checks the format.
- No mention of any AI tool or vendor and no `Co-Authored-By` trailer in commits, branches, PR texts, code, configs or
  `docs/` (the git hooks check every commit; the assistant's own instruction file and configuration folder are the
  only exceptions). Never `--no-verify`, never force-push.
- `git add` and `git commit` in separate commands. Never commit `.env`, keys, certificates, `target/`, `node_modules/`,
  `dist/`, uploads or local assistant settings (`settings.local.json`).
- CI must be green before a merge into `main`; a merge into `main` deploys to beta.
- Docker images: multi-stage, non-root, pinned base versions, health check on `/livez`.

## Content rules (carried over from the static blog)

- No source credits in posts: no credit line, "adapted from", "based on", reference list or "according to X".
- Drafts are never public: every public query, the sitemap, RSS, search and Open Graph pages see published posts only.
- A published slug never changes without a redirect created in the same action.
- YouTube loads only on click (thumbnail first, the iframe after the click).
- No images of public figures, in posts, seeds or test data.

## Documentation

- Every document, comment, commit message and UI text is in English.
- Explain a technical term the first time a document uses it; keep `docs/` in sync with the code.

## Do not

- Do not add a library, framework or outside service that is not in ARCHITECTURE §2 without the owner's approval (and an
  ADR); put the question into `docs/WAITING_ON_USER.md` and take the option that needs none.
- Do not add a secret to the repository, to GitHub or to a document; never touch the VPS, Cloudflare or GitHub settings
  from a phase run.
- Do not create shared entity modules or a "common domain"; do not use distributed or cross-schema transactions.
- Do not swallow exceptions; do not leave a TODO without reporting it; do not claim tests pass without running them.
