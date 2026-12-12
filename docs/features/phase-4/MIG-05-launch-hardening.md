# MIG-05 — Launch hardening

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | frontend, deploy (+ CI) |
| Status | Done (unverified: the CI job `e2e`) |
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
- [x] Launch specs (decision 17) in `frontend/e2e/launch/`, base URL from `E2E_BASE_URL`, `ignoreHTTPSErrors`, a Playwright project `launch` separate from the stub smoke tests: (1) a guest registers, the verification link is read from Mailpit's API (`E2E_MAILPIT_URL`), verified, logs in, starts a thread, a second member replies and reports the reply, the Moderator's queue (the Administrator) shows it; (2) the bootstrap Administrator accepts the invitation from Mailpit, sets up TOTP (codes computed by a small RFC 6238 helper over Node's `crypto`, no library), writes a post with a code block and publishes it, the post is on `/posts/<slug>/` and in `/rss.xml`; (3) a member creates a trading account and imports Phase 3's MT5 HTML fixture, the trades list shows its trades. Each spec listens to the console and fails on a Content-Security-Policy violation (derived)
- [x] `deploy/e2e/compose.e2e.yml` overrides `deploy/prod/compose.prod.yml`: Mailpit as the SMTP host, `DOMAIN=localhost`, `SITE_BETA=true`, `BOOTSTRAP_ADMIN_EMAIL`, a test `TOTP_ENCRYPTION_KEY`, the certificate pair the job generates, the image tag built in the job; no secret of the real deployment (derived)
- [x] CI job `e2e` in `ci.yml` (decision 17): on pushes of `main` and `feat/phase-*/build`, after `backend` and `frontend`; builds the image with the plain `backend/Dockerfile`, creates the self-signed pair, starts the stack with the two compose files and `--wait`, runs `check-launch.sh --privacy-warn-only`, MIG-02's `check-old-paths.sh`, then `corepack pnpm exec playwright install --with-deps chromium` and the `launch` project; uploads the Playwright report on failure; stops the stack. Here (no browser, proxy) the check is `corepack pnpm exec playwright test --project launch --list` and `typecheck`; the job's run on the pushed branch is read before MIG-05 counts as green (derived)
- [x] `check-launch.sh` (decision 18): `Strict-Transport-Security`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, the exact `Content-Security-Policy` of the Caddyfile, no `Server` header, `X-Robots-Tag` present while beta and absent after (flag `--expect-indexing`), `X-Robots-Tag: noindex` on `/preview` (the Phase 2 CMS-15 carry-over, added to the Caddyfile here); `/actuator/health` and `/v3/api-docs` not served by the app through Caddy; failed logins of an unknown address past the budget → `429` with `Retry-After`; `/api/v1/public/pages/privacy` not the CMS-18 placeholder (a failure, or a warning with `--privacy-warn-only`); exits non-zero on any failure (derived)
- [x] Image scan (decision 19): not added (no scanner in ARCHITECTURE §2); WAITING_ON_USER A8; `pnpm audit --prod --audit-level high` stays in CI and passes; the criterion is recorded in §7 as waiting on A8 (derived)
- [x] Restore drill (decision 20): `restore-drill.sh` starts the fake S3 target of OPS-11, runs `backup.sh` against the running local production stack, starts fresh volumes, runs `fetch.sh latest`, `pg_restore --no-owner`, untars uploads and keys, starts the app (`--wait`), compares `counts.tsv` with the restored database, prints the elapsed time; DEPLOYMENT §9 gains "Restore drill" with the date, the duration and the command; the drill from R2 on a scratch VPS is W19 (derived)
- [x] Error pages (decision 21): the route error page for any render error of a lazy group (test: a component that throws shows it, without the error text); the maintenance page answered by Caddy for page requests when the app is down (`503`, `Retry-After: 60`, the page has no script and loads only its own CSS, allowed by the CSP); `/api/*` keeps its status and the API client shows "The site is being updated, try again in a minute." for `502`–`504` (one message, test) (derived)
- [x] Privacy policy (decision 22): `docs/PRIVACY_POLICY_DRAFT.md`, a factual draft from the code and W15's list (account data, sessions and devices, forum posts kept as "Deleted member", the private journal and its export and deletion, newsletter subscriptions and unsubscribe, the daily view hash with no raw IP, emails through Resend, backups in R2 for 14 days and 6 months, the Member's rights: export, deletion), with no legal promise beyond what the code does; W15 names the file; the owner publishes it (derived)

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

Built in one worktree run (slices C and D). The first criterion (the launch as a whole) waits on three things outside
this run: the first green run of the CI job `e2e` (the Playwright launch tests have never run, see below), A8 (the image
scan) and W15 (the privacy policy published by the owner).

- **Frontend (C).** `RouteErrorPage` ("Something went wrong", a link home, no error text) is the `errorElement` of the
  top route and of a pathless route inside `PublicLayout`, so a render error of any route group (a broken lazy chunk
  included) shows it with the site's header. The API client gives `UPDATING_MESSAGE` ("The site is being updated, try
  again in a minute.", `errorMessages.ts`) for a `502`, `503` or `504` without a problem document; the status is kept.
  `frontend/public/maintenance.html` and `maintenance.css` (no script, a 60-second meta refresh) land in the build root.
  Tests: `RouteErrorPage.test.tsx` (the real route table, a throwing group: the page, the link, the header, no error
  text, the title), `client.test.ts` (502, 503, 504).
- **Launch tests (d17).** `frontend/e2e/launch/`: `admin.setup.ts` (Playwright project `launch-setup`: the bootstrap
  Administrator accepts the invitation from Mailpit, sets up TOTP with codes from `totp.ts`, RFC 6238 over Node's
  `crypto`, logs in again with a code, creates the forum category "Launch tests" for every member, since both seeded
  categories are staff-only), `forum.spec.ts`, `publish.spec.ts`, `journal.spec.ts` (project `launch`, depends on the
  setup, one worker), `support.ts` (Mailpit search, register-verify-login, the Administrator's login with a fresh TOTP
  step, the CSP console watch as an automatic fixture that fails the test). `playwright.config.ts`: projects
  `chromium` (smoke, `pnpm test:e2e` runs only it), `launch-setup`, `launch`; no `webServer` when `E2E_BASE_URL` is set.
  `tsconfig.e2e.json` brings `e2e/` and the config under `typecheck` (the smoke spec included).
- **Launch stack.** `deploy/e2e/compose.e2e.yml` (Mailpit, the certificate mount, HTTPS on `E2E_HTTPS_PORT`, the status
  files on `/dev/null`), `deploy/e2e/e2e.env` (the test values), `deploy/e2e/stack.sh up|down|compose`.
- **Caddyfile** (blocks marked `# MIG-05`): the security headers moved into the snippet `(security_headers)`, imported by
  the site and by `handle_errors`; `X-Robots-Tag: noindex` on `/preview` (CMS-15); `handle_errors` answers a page request
  with a `502`–`504` with `maintenance.html`, `503`, `Retry-After: 60`, `Cache-Control: no-store`.
- **`check-launch.sh` (d18)** and **`restore-drill.sh` (d20)**; the CI job `e2e` and a `deploy-files` step (the launch
  stack's compose files parse, the three scripts pass `sh -n`); DEPLOYMENT §9 "Restore drill" with the first line;
  LOCAL_DEVELOPMENT "Launch stack"; `docs/PRIVACY_POLICY_DRAFT.md` (d22, W15 already names it); GLOSSARY: Launch stack,
  Launch check, Maintenance page, Restore drill; ARCHITECTURE tree and CI/CD row.
- **Image scan (d19):** waits on A8; `pnpm audit --prod --audit-level high` stays in the `frontend` job.

Checks run here: `caddy validate` and `caddy fmt` (no diff) of the Caddyfile in `caddy:2.8.4-alpine`; the launch stack
started locally with `stack.sh up` (ports moved, an image made of the last local app image plus the two maintenance
files, since the plain image cannot be built here); `check-launch.sh https://localhost:18443 --insecure`: every header,
`/preview`, the three hidden endpoints and the `429` with `Retry-After` on the sixth failed login passed; `/` answered
`404` (that older local image predates MIG-03's head-tag route for `/`) and the privacy line failed as expected (W15).
App stopped: a page request answered `503`, `Retry-After: 60`, the CSP and the page without a script; `/api/*` kept
`502`. `restore-drill.sh` (with a substitute backup image, see deviations): 103 tables equal, the restored app ready;
backup 1 s, restore 19 s. Frontend: `format:check`, `lint`, `typecheck`, `test` (183 files, 1000 tests), `build` (bundle
check ok); `playwright test --project launch --list` lists the setup and the three flows. The TOTP helper matches the
RFC 6238 SHA-1 vectors (checked once with Node). Compose `config -q` of both stacks, `check-env-example.sh`, `sh -n` of
the scripts. No backend change.

Deviations:
1. The launch check runs after the Playwright run in the job (the spec lists it first): its six failed logins block
   every login from the runner's address for 15 minutes (`login:ip`, IDN-03), which the launch tests need. Seen here:
   a login after the check answered `429` for the rest of the window. The step runs `if: !cancelled()`, so a failed
   Playwright run still gets the check. The script and LOCAL_DEVELOPMENT say so.
2. The test values live in `deploy/e2e/e2e.env`, read with `--env-file` by `stack.sh`; the override holds the structure
   (Mailpit, mounts, ports). One `--env-file` also keeps a local `deploy/prod/.env` from being read.
3. The restore drill compares the row counts after `pg_restore` and before the app starts (the spec lists the app
   first), as `restore-test.sh` does: the app's jobs may change rows once it runs. It restores into a second compose
   project (`efz-drill`) instead of replacing the stack's volumes, so a drill never deletes the data it backed up.
4. `handle_errors` without status arguments, the codes in the named matcher: Caddy 2.8.4 drops a named matcher inside
   `handle_errors 502 503 504 { … }` (seen with `caddy adapt`: every error got the maintenance page, `/api/*` too).
5. The security headers became a snippet: `handle_errors` responses skip the site's deferred `header` block (seen:
   no CSP, a `Server` header on the maintenance page), so both import it.
6. The forum flow's report is sent by the thread's author (the report button is hidden on one's own reply): the second
   member replies, the first reports the reply.
7. The backup image cannot be built on this machine (its Alpine mirror is blocked by the proxy); the drill takes
   `BACKUP_IMAGE`, and here ran with a substitute kept outside the repository (the same scripts; curl and openssl of the
   app image, the PostgreSQL 16 client tools of `postgres:16.4-bookworm`).

Follow-ups: read the first run of the CI job `e2e` on the pushed phase branch before calling MIG-05 green: the launch
specs were written from the pages' source and never ran in a browser, so a selector may need a fix; the job references
MIG-02's `deploy/prod/test/check-old-paths.sh` (MIG-02 merges first). A8 (image scan) and W15 (privacy text) stay with
the owner; W19 adds the R2 drill's line to DEPLOYMENT §9.

Phase close (2026-12-12), on the Launch stack with an image of the current code (plan §9): `check-launch.sh` green but
the privacy line (W15, expected); the maintenance page with the app stopped (`503`, `Retry-After: 60`, the CSP, no
script; `/api/*` `502`); `restore-drill.sh` with the imported fixture data: 103 tables equal, backup 1 s, restore 25 s
(DEPLOYMENT §9 line added); `playwright test --project launch --list` lists the setup and the three flows. The
Playwright run itself still waits on the CI job `e2e` (no browser here), so the status stays `Done (unverified: the CI
job e2e)` until the orchestrator reads that run.
