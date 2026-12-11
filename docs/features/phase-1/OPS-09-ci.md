# OPS-09 — CI

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | ci |
| Status | Done |
| Depends on | OPS-01, OPS-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-09 |

## 1. Goal

Every push and pull request runs the whole backend and frontend checks on GitHub's runners, Docker included, so the
integration tests this Mac cannot run are run on every push of the phase branch (plan decision 4).

## 2. API

—

## 3. Rules and acceptance criteria

- [x] `.github/workflows/ci.yml` as ADR 0017: backend verify and Spotless, frontend checks and build with the bundle check,
      Playwright smoke; runs on push and pull request; green on `main`
- [x] Jobs: `backend` (Temurin 21, Maven cache; `./mvnw -B clean verify -Pcoverage -Dit.requireDocker=true` and
      `./mvnw -B spotless:check`), `frontend` (Node 22, `corepack enable`, pnpm store cache;
      `corepack pnpm install --frozen-lockfile`, `format:check`, `lint`, `typecheck`, `test`, `build`, `pnpm audit --prod
      --audit-level high`), `smoke` (needs both: PostgreSQL 16 service, the jar from the backend job's artifact started with
      the `ci` settings, `vite preview` proxied to it, `SMOKE_API=live corepack pnpm test:e2e` with Chromium) (derived)
- [x] `concurrency: ci-${{ github.ref }}` with `cancel-in-progress: true` (Actions minutes, plan §7) (derived)
- [x] `permissions: contents: read`; no secret is used (derived)
- [x] The JaCoCo HTML report and the Playwright report uploaded as artifacts on failure (derived)
- [x] Until a module has code, the coverage gate counts only existing classes (an empty set passes) (derived)
- [x] "Green on `main`" is checked at the merge (the close); on the branch, every push's run is read by the orchestrator
      (plan §10) (derived)

## 4. Data and events

—

## 5. Security

No secret in CI; third-party actions pinned to a major version of `actions/*` only (`checkout`, `setup-java`,
`setup-node`, `cache`, `upload-artifact`, `download-artifact`); nothing else.

## 6. Frontend

—

## 7. Result

Built `.github/workflows/ci.yml` with the three jobs of section 3: `backend` (Temurin 21, Maven cache, `clean verify
-Pcoverage -Dit.requireDocker=true`, `spotless:check`; uploads the jar, and the JaCoCo report on failure), `frontend` (Node 22,
corepack, pnpm store cache, the six checks and `pnpm audit --prod --audit-level high`; uploads `dist`) and `smoke` (needs
both; PostgreSQL 16 service, the jar started, `vite preview` over the downloaded `dist`, `SMOKE_API=live`, Chromium;
Playwright results uploaded on failure). `concurrency` cancels older runs, `permissions: contents: read`, no secret, only
`actions/*@v4`.

Deviations:

- "The `ci` settings" is the existing `local` profile plus environment variables (service database, temp upload and key
  folders): no `application-ci.yml` was added. The profile listens on 8180, where `vite.config.ts` proxies `/api`.
- The smoke job reuses the `dist` the frontend job built (artifact) instead of building again; it still installs
  dependencies for `vite preview` and Playwright.
- Playwright reporter in CI is `github`, so only `test-results` (traces) is uploaded, not an HTML report.

Not run here (no Docker, no runner): the YAML parses; `actionlint` is not installed. The first run on the hosted runners
after the push is the check; the orchestrator reads it.
- Verified: CI runs on `feat/phase-1/build` and `main` are green (last 47726956203 on 0b10a23), including the Testcontainers job and the Playwright smoke. Status `Done`.
