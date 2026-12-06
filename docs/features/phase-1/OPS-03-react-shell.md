# OPS-03 — React shell

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | frontend (+ the OpenAPI document test in the backend) |
| Status | Planned |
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

- [ ] Vite + React 18 + Ant Design app with layouts Public, Account, Admin (Journal added in Phase 3); routes are lazy
      chunks; axios client with bearer token and one refresh on 401; Zustand auth store with the access token in memory
      only; `<Can perm>`; `usePageTitle` on every route; 404 page; `sh scripts/gen-api.sh` generates
      `src/shared/types/api.ts`; `scripts/check-bundles.mjs` fails the build when the public chunk reaches admin code;
      Vitest and one Playwright smoke test
- [ ] `frontend/package.json` pins `"packageManager": "pnpm@9.15.9"`; scripts `dev` (port 5183, proxy `/api`, `/media`,
      `/.well-known` → `http://localhost:8180`), `build` (`tsc -b && vite build && node scripts/check-bundles.mjs`), `test`
      (Vitest), `test:e2e` (Playwright), `lint`, `typecheck`, `format`, `format:check`, `gen:api`
      (openapi-typescript `openapi/platform.json` → `src/shared/types/api.ts`) (derived, plan decision 6)
- [ ] TypeScript strict, no `any` (ESLint rule); folders as ARCHITECTURE §8 (`app/`, `features/`, `shared/`) (derived)
- [ ] Route groups and chunks: `public` (`/`, 404), `auth`, `account`, `admin`; later features add their pages to these
      groups; `check-bundles.mjs` reads `dist/.vite/manifest.json` and fails when the entry or the `public` chunk
      (transitively) imports `src/features/admin`, `src/features/journal` or a `@tiptap/*` module; a test plants a
      violation (derived)
- [ ] Axios client in `shared/api`: `Authorization: Bearer` from the store; on `401` one `POST /api/v1/auth/refresh`
      (`withCredentials`) shared by concurrent requests, then one retry; a failed refresh clears the store and sends to
      `/login?next=`; `ProblemDetail.code` → `ApiError`; one file `shared/api/errorMessages.ts` maps codes to English
      messages, unknown codes to a generic message, never a stack trace (derived)
- [ ] Auth store (Zustand): `accessToken`, `user` (id, handle, displayName, roles, perms, mfa) decoded from the token's
      claims, `setSession`, `clear`; nothing in `localStorage`/`sessionStorage` (a test asserts it) (derived)
- [ ] `<Can perm="…">` and `RequireAuth` / `RequirePerm` route guards; Account and Admin layouts wrap their routes in
      them (derived)
- [ ] At start the app calls refresh once to restore a session from the cookie (silent; a `401` leaves the guest state)
      (derived)
- [ ] `usePageTitle(title)` sets `<title> · EdgeFromZero`; every route uses it (derived)
- [ ] `scripts/gen-api.sh` (repository root): runs `(cd backend && ./mvnw -q -Dit.test=OpenApiDocumentIT
      -Dopenapi.write=true verify -DskipUnitTests)` or equivalent, which writes `frontend/openapi/platform.json`, then
      `gen:api` with the first available of `corepack pnpm`, `pnpm`, `npx --yes pnpm@9` (derived, decision 6)
- [ ] `OpenApiDocumentIT` starts **the web layer only**: every `@RestController`, each constructor dependency of a
      controller registered as a Mockito mock automatically, no DataSource, Flyway or JPA; it runs without Docker and a
      new controller needs no change to it (derived, plan decision 5)
- [ ] Playwright: `frontend/e2e/smoke.spec.ts` against `vite preview`; `SMOKE_API=stub` (default) answers `/api` with
      `page.route` (refresh → `401`), `SMOKE_API=live` uses the real API (CI, OPS-09); checks the home page title and the
      404 page (derived, plan decision 7)
- [ ] Component tests: the client's single refresh under two concurrent 401s, `<Can>`, the guards, `usePageTitle`, the 404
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

