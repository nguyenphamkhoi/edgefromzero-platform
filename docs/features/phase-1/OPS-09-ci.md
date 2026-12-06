# OPS-09 — CI

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | ci |
| Status | Planned |
| Depends on | OPS-01, OPS-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-09 |

## 1. Goal

Every push and pull request runs the whole backend and frontend checks on GitHub's runners, Docker included, so the
integration tests this Mac cannot run are run on every push of the phase branch (plan decision 4).

## 2. API

—

## 3. Rules and acceptance criteria

- [ ] `.github/workflows/ci.yml` as ADR 0017: backend verify and Spotless, frontend checks and build with the bundle check,
      Playwright smoke; runs on push and pull request; green on `main`
- [ ] Jobs: `backend` (Temurin 21, Maven cache; `./mvnw -B clean verify -Pcoverage -Dit.requireDocker=true` and
      `./mvnw -B spotless:check`), `frontend` (Node 22, `corepack enable`, pnpm store cache;
      `corepack pnpm install --frozen-lockfile`, `format:check`, `lint`, `typecheck`, `test`, `build`, `pnpm audit --prod
      --audit-level high`), `smoke` (needs both: PostgreSQL 16 service, the jar from the backend job's artifact started with
      the `ci` settings, `vite preview` proxied to it, `SMOKE_API=live corepack pnpm test:e2e` with Chromium) (derived)
- [ ] `concurrency: ci-${{ github.ref }}` with `cancel-in-progress: true` (Actions minutes, plan §7) (derived)
- [ ] `permissions: contents: read`; no secret is used (derived)
- [ ] The JaCoCo HTML report and the Playwright report uploaded as artifacts on failure (derived)
- [ ] Until a module has code, the coverage gate counts only existing classes (an empty set passes) (derived)
- [ ] "Green on `main`" is checked at the merge (the close); on the branch, every push's run is read by the orchestrator
      (plan §10) (derived)

## 4. Data and events

—

## 5. Security

No secret in CI; third-party actions pinned to a major version of `actions/*` only (`checkout`, `setup-java`,
`setup-node`, `cache`, `upload-artifact`, `download-artifact`); nothing else.

## 6. Frontend

—

## 7. Result

