# MIG-05 — Launch hardening

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | frontend, deploy (+ CI) |
| Status | Planned |
| Depends on | MIG-02 (Caddyfile merge order) |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 4, MIG-05 |

Slices: C frontend · D deploy and CI. Migration prefix `V2026121405` (no migration). Decisions 17–22 of the
[phase plan](README.md).

## 1. Goal

Before the domain moves, the owner has proof that the main flows work on the production stack, that the headers and
limits are in place, that a backup can be restored in a known time, and that readers see a proper page when something
fails or the app is being deployed.

## 2. API

No endpoint. Pages and files:

| What | Where |
|---|---|
| 500 page | the SPA's route `errorElement` ("Something went wrong", a link home, no stack trace) |
| Maintenance page | `frontend/public/maintenance.html` → `/srv/web/maintenance.html`, answered by Caddy `handle_errors 502 503 504` with `503` and `Retry-After: 60` for page requests |
| Launch check | `deploy/prod/test/check-launch.sh <base> [--insecure] [--privacy-warn-only]` |
| Restore drill | `deploy/backup/test/restore-drill.sh` |
| Launch tests | `frontend/e2e/launch/*.spec.ts`, CI job `e2e` |

## 3. Rules and acceptance criteria

- [ ] Playwright end-to-end tests of the main flows against the production compose (register → verify → post → reply → report; publish; journal import); CSP and security headers checked; rate limits verified; `pnpm audit` and the image scan clean of high findings; a restore drill on a scratch VPS or locally from the R2 backup, timed; 404, 500 and maintenance pages; privacy policy published
- [ ] Launch specs (decision 17) in `frontend/e2e/launch/`, base URL from `E2E_BASE_URL`, `ignoreHTTPSErrors`, a Playwright project `launch` separate from the stub smoke tests: (1) a guest registers, the verification link is read from Mailpit's API (`E2E_MAILPIT_URL`), verified, logs in, starts a thread, a second member replies and reports the reply, the Moderator's queue (the Administrator) shows it; (2) the bootstrap Administrator accepts the invitation from Mailpit, sets up TOTP (codes computed by a small RFC 6238 helper over Node's `crypto`, no library), writes a post with a code block and publishes it, the post is on `/posts/<slug>/` and in `/rss.xml`; (3) a member creates a trading account and imports Phase 3's MT5 HTML fixture, the trades list shows its trades. Each spec listens to the console and fails on a Content-Security-Policy violation (derived)
- [ ] `deploy/e2e/compose.e2e.yml` overrides `deploy/prod/compose.prod.yml`: Mailpit as the SMTP host, `DOMAIN=localhost`, `SITE_BETA=true`, `BOOTSTRAP_ADMIN_EMAIL`, a test `TOTP_ENCRYPTION_KEY`, the certificate pair the job generates, the image tag built in the job; no secret of the real deployment (derived)
- [ ] CI job `e2e` in `ci.yml` (decision 17): on pushes of `main` and `feat/phase-*/build`, after `backend` and `frontend`; builds the image with the plain `backend/Dockerfile`, creates the self-signed pair, starts the stack with the two compose files and `--wait`, runs `check-launch.sh --privacy-warn-only`, MIG-02's `check-old-paths.sh`, then `corepack pnpm exec playwright install --with-deps chromium` and the `launch` project; uploads the Playwright report on failure; stops the stack. Here (no browser, proxy) the check is `corepack pnpm exec playwright test --project launch --list` and `typecheck`; the job's run on the pushed branch is read before MIG-05 counts as green (derived)
- [ ] `check-launch.sh` (decision 18): `Strict-Transport-Security`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, the exact `Content-Security-Policy` of the Caddyfile, no `Server` header, `X-Robots-Tag` present while beta and absent after (flag `--expect-indexing`), `X-Robots-Tag: noindex` on `/preview` (the Phase 2 CMS-15 carry-over, added to the Caddyfile here); `/actuator/health` and `/v3/api-docs` not served by the app through Caddy; failed logins of an unknown address past the budget → `429` with `Retry-After`; `/api/v1/public/pages/privacy` not the CMS-18 placeholder (a failure, or a warning with `--privacy-warn-only`); exits non-zero on any failure (derived)
- [ ] Image scan (decision 19): not added (no scanner in ARCHITECTURE §2); WAITING_ON_USER A8; `pnpm audit --prod --audit-level high` stays in CI and passes; the criterion is recorded in §7 as waiting on A8 (derived)
- [ ] Restore drill (decision 20): `restore-drill.sh` starts the fake S3 target of OPS-11, runs `backup.sh` against the running local production stack, starts fresh volumes, runs `fetch.sh latest`, `pg_restore --no-owner`, untars uploads and keys, starts the app (`--wait`), compares `counts.tsv` with the restored database, prints the elapsed time; DEPLOYMENT §9 gains "Restore drill" with the date, the duration and the command; the drill from R2 on a scratch VPS is W19 (derived)
- [ ] Error pages (decision 21): the route error page for any render error of a lazy group (test: a component that throws shows it, without the error text); the maintenance page answered by Caddy for page requests when the app is down (`503`, `Retry-After: 60`, the page has no script and loads only its own CSS, allowed by the CSP); `/api/*` keeps its status and the API client shows "The site is being updated, try again in a minute." for `502`–`504` (one message, test) (derived)
- [ ] Privacy policy (decision 22): `docs/PRIVACY_POLICY_DRAFT.md`, a factual draft from the code and W15's list (account data, sessions and devices, forum posts kept as "Deleted member", the private journal and its export and deletion, newsletter subscriptions and unsubscribe, the daily view hash with no raw IP, emails through Resend, backups in R2 for 14 days and 6 months, the Member's rights: export, deletion), with no legal promise beyond what the code does; W15 names the file; the owner publishes it (derived)

## 4. Data and events

None. Files: `frontend/src/app/` (error element), `frontend/public/maintenance.html` (+ its CSS), `frontend/e2e/launch/`,
`frontend/playwright.config.ts`, `frontend/src/shared/api` (the `502`–`504` message), `deploy/prod/Caddyfile`
(`handle_errors`, `/preview` header, marked `# MIG-05`), `deploy/e2e/compose.e2e.yml`, `deploy/prod/test/check-launch.sh`,
`deploy/backup/test/restore-drill.sh`, `.github/workflows/ci.yml`, `docs/DEPLOYMENT.md` §9, `docs/LOCAL_DEVELOPMENT.md`
(running the launch check and the drill), `docs/PRIVACY_POLICY_DRAFT.md`, `docs/WAITING_ON_USER.md` (W15 note).

## 5. Security

The e2e override holds only test values (generated in the job); no repository secret is used by the `e2e` job. The
launch check is read-only except the failed logins of an unknown address (a throwaway address per run). The maintenance
page holds no script.

## 6. Frontend

The route error element on every route group (shell chunk, small); the API client's message for `502`–`504`; the
maintenance HTML outside the SPA. Tests: the error element, the message.

## 7. Result

Filled when built.
