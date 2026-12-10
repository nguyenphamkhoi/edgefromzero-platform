# OPS-03 — React shell

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | frontend (+ the OpenAPI document test in the backend) |
| Status | Done |
| Depends on | OPS-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-03 |

## 1. Goal

Every later feature can add a lazy route with its page, call the API with generated types and a refreshed token, and gate
it by permission; the public chunk stays free of admin and journal code.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/v3/api-docs` | local profile only (`springdoc.api-docs.enabled=false` elsewhere) | — | OpenAPI 3 JSON | — |

## 3. Rules and acceptance criteria

- [x] Vite + React 18 + Ant Design app with layouts Public, Account, Admin (Journal added in Phase 3); routes are lazy
      chunks; axios client with bearer token and one refresh on 401; Zustand auth store with the access token in memory
      only; `<Can perm>`; `usePageTitle` on every route; 404 page; `sh scripts/gen-api.sh` generates
      `src/shared/types/api.ts`; `scripts/check-bundles.mjs` fails the build when the public chunk reaches admin code;
      Vitest and one Playwright smoke test
- [x] `frontend/package.json` pins `"packageManager": "pnpm@9.15.9"`; scripts `dev` (port 5183, proxy `/api`, `/media`,
      `/.well-known` → `http://localhost:8180`), `build` (`tsc -b && vite build && node scripts/check-bundles.mjs`), `test`
      (Vitest), `test:e2e` (Playwright), `lint`, `typecheck`, `format`, `format:check`, `gen:api`
      (openapi-typescript `openapi/platform.json` → `src/shared/types/api.ts`) (derived, plan decision 6)
- [x] TypeScript strict, no `any` (ESLint rule); folders as ARCHITECTURE §8 (`app/`, `features/`, `shared/`) (derived)
- [x] Route groups and chunks: `public` (`/`, 404), `auth`, `account`, `admin`; later features add their pages to these
      groups; `check-bundles.mjs` reads `dist/.vite/manifest.json` and fails when the entry or the `public` chunk
      (transitively) imports `src/features/admin`, `src/features/journal` or a `@tiptap/*` module; a test plants a
      violation (derived)
- [x] Axios client in `shared/api`: `Authorization: Bearer` from the store; on `401` one `POST /api/v1/auth/refresh`
      (`withCredentials`) shared by concurrent requests, then one retry; a failed refresh clears the store and sends to
      `/login?next=`; `ProblemDetail.code` → `ApiError`; one file `shared/api/errorMessages.ts` maps codes to English
      messages, unknown codes to a generic message, never a stack trace (derived)
- [x] Auth store (Zustand): `accessToken`, `user` (id, handle, displayName, roles, perms, mfa) decoded from the token's
      claims, `setSession`, `clear`; nothing in `localStorage`/`sessionStorage` (a test asserts it) (derived)
- [x] `<Can perm="…">` and `RequireAuth` / `RequirePerm` route guards; Account and Admin layouts wrap their routes in
      them (derived)
- [x] At start the app calls refresh once to restore a session from the cookie (silent; a `401` leaves the guest state)
      (derived)
- [x] `usePageTitle(title)` sets `<title> · EdgeFromZero`; every route uses it (derived)
- [x] `scripts/gen-api.sh` (repository root): runs `(cd backend && ./mvnw -q -Dit.test=OpenApiDocumentIT
      -Dopenapi.write=true verify -DskipUnitTests)` or equivalent, which writes `frontend/openapi/platform.json`, then
      `gen:api` with the first available of `corepack pnpm`, `pnpm`, `npx --yes pnpm@9` (derived, decision 6)
- [x] `OpenApiDocumentIT` starts **the web layer only**: every `@RestController`, each constructor dependency of a
      controller registered as a Mockito mock automatically, no DataSource, Flyway or JPA; it runs without Docker and a
      new controller needs no change to it (derived, plan decision 5)
- [ ] Playwright (written, not run here: Playwright 1.65 has no browser for macOS 13): `frontend/e2e/smoke.spec.ts` against `vite preview`; `SMOKE_API=stub` (default) answers `/api` with
      `page.route` (refresh → `401`), `SMOKE_API=live` uses the real API (CI, OPS-09); checks the home page title and the
      404 page (derived, plan decision 7)
- [x] Component tests: the client's single refresh under two concurrent 401s, `<Can>`, the guards, `usePageTitle`, the 404
      page (derived)

## 4. Data and events

—

## 5. Security

The access token lives only in memory; the refresh cookie is `HttpOnly` and never read by script. API docs are not
served outside the local profile.

## 6. Frontend

Lazy chunks `public`, `auth`, `account`, `admin`. Pages: `HomePage` (placeholder: "The blog moves here in Phase 2"),
`NotFoundPage`. Layouts: `PublicLayout` (header with login/register or the account menu), `AccountLayout`, `AdminLayout`
(side menu items gated by `<Can>`).

## 7. Result

Slice A: springdoc-openapi-starter-webmvc-api 2.8.17 (API only, no UI) in `backend/pom.xml`;
`springdoc.api-docs.enabled=false` in `application.yml`, `true` in the new `application-local.yml`. `OpenApiDocumentIT`
(package `app`, so `-Dmodule=app` runs it) is a `@WebMvcTest` over every controller with a bean-factory post-processor
that registers a Mockito mock for each constructor dependency of a `com.edgefromzero` `@RestController`; no DataSource,
Flyway or JPA, no Docker. It asserts an OpenAPI 3 document at `/v3/api-docs` and, with `-Dopenapi.write=true`, writes it
to `-Dopenapi.output` (default `target/openapi.json`). `scripts/gen-api.sh` runs it through `./mvnw verify` (unit tests
and `spotless:check` skipped) and writes `backend/target/openapi.json`; when `frontend/package.json` exists it copies the
document to `frontend/openapi/platform.json` and runs `gen:api` with `corepack pnpm`, `pnpm` or `npx --yes pnpm@9`.
Deviation: the Maven output is `backend/target/openapi.json` first (so the script does not create `frontend/` before
the Vite scaffold), and the copy to `frontend/openapi/platform.json` happens only when `frontend/package.json` exists.
Checks: `./mvnw clean verify -Dmodule=app`, `spotless:apply` and `spotless:check`, `sh -n` and `sh scripts/gen-api.sh`
(TypeScript step skipped, exit 0) ran green; the TypeScript step is not run yet (no `frontend/`).

Slice C1: `frontend/` scaffold: Vite 8, React 18, Ant Design 6, React Router 7, TypeScript strict, ESLint (flat config,
`no-explicit-any` as error, react-hooks), Prettier, Vitest + Testing Library (jsdom). `pnpm@9.15.9` pinned. `vite.config.ts`
serves `dev` and `preview` on port 5183 with `/api`, `/media`, `/.well-known` proxied to `http://localhost:8180`, writes
the build manifest, and splits `features/admin`, `features/journal` and `@tiptap/*` into named chunks. Lazy route-group
chunks `public`, `auth`, `account`, `admin` (`src/app/groups/*.tsx`, imported in `src/app/groups/lazyGroups.ts`), layouts
`PublicLayout`, `AccountLayout`, `AdminLayout` (`src/app/layouts/`), `HomePage`, `NotFoundPage`, login and register
placeholders, `usePageTitle` on every page. `scripts/check-bundles.mjs` (run by `build`) reads the manifest and its test
plants violations. `gen:api` writes `src/shared/types/api.ts` from `openapi/platform.json`.
Deviations: none from the spec; dependencies match ARCHITECTURE §2 for what C1 uses (TanStack Query, Zustand, axios,
react-hook-form and zod are added by C2 and later features, when first used). The group files were moved out of
`router.tsx` into `lazyGroups.ts` to clear the react-refresh lint warnings.
Checks (in `frontend/`, via `npx --yes pnpm@9`): `install`, `format:check`, `lint` (0 warnings), `typecheck`, `test` (6
tests), `build` (with `check-bundles`: ok) green; `sh scripts/gen-api.sh` regenerated `api.ts` and the checks stayed
green. `dist/` and `node_modules/` are ignored; `pnpm-lock.yaml` kept. Playwright and the C2 items are not done.

Slice C2: `shared/api/client.ts` (axios; bearer from the store; on `401` of a non-auth call one shared
`POST /api/v1/auth/refresh` with `withCredentials`, then one retry; a failed refresh clears the store and runs the
session-lost handler, by default a redirect to `/login?next=`), `ApiError` (status, `ProblemDetail.code`) and
`errorMessages.ts` (code to English message, unknown code to a generic one). Zustand `shared/auth/authStore.ts`
(`accessToken`, `user` decoded from the claims, `setSession`, `clear`, plus a `ready` flag set when the silent restore
at start ends, so guards do not redirect before it), `Can`, `RequireAuth`, `RequirePerm` (one permission or any of a
list), `restoreSession` (called once from `App`; a failure leaves the guest state), `logout`. TanStack Query provider in
`App.tsx`. The router wraps `account/*` in `RequireAuth` and `admin/*` in `RequirePerm` (entry permissions
`ADMIN_ENTRY_PERMS`); `AdminLayout` filters its menu items by permission; `PublicLayout` shows login/register or an
account menu with the handle and a log-out item. `e2e/smoke.spec.ts` and `playwright.config.ts` (webServer `vite
preview` on 5183; `SMOKE_API=stub` default routes `/api/**` to a 401, `live` uses the real API); script `test:e2e`;
Vitest excludes `e2e/`. Dependencies: axios 1.22, zustand 5.1, @tanstack/react-query 5.108, @playwright/test 1.65 (all in
ARCHITECTURE §2).
Deviations: (1) ADR 0005 lists the claims `sub`, `sid`, `roles`, `perms`, `mfa` only; `handle` and `displayName` are read
from claims of those names when present and are empty strings until identity adds them (follow-up for IDN-03/IDN-04, or
fetch the profile). (2) The admin entry permission is not specified; `ADMIN_ENTRY_PERMS` lists five staff permissions
and each admin page must still check its own. (3) Menu items are filtered with the `<Can>` rule (`hasPerm`) because an
antd `Menu` item cannot be wrapped in a component. (4) `logout` calls `POST /api/v1/auth/logout`, which IDN-05 builds.
Checks (in `frontend/`, `npx --yes pnpm@9`): `install`, `format:check`, `lint`, `typecheck`, `test` (23 tests in 7
files), `build` (bundle check ok) green. `playwright install chromium` (and webkit) failed: "Playwright does not support
chromium on mac13", so `test:e2e` did not run: `Done (unverified: Playwright)`; run it on the work machine or in CI.
- Verified 2026-12-10 on the work machine: `corepack pnpm build` (bundle check) and `corepack pnpm test:e2e` green, 5 Playwright tests in Chromium. Status `Done`.
