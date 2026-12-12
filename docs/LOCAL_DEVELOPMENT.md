# Local development

How to run the platform on a developer machine: PostgreSQL and Mailpit in Docker, the backend and the frontend on the host.

## Prerequisites

| Tool | Version | Notes |
|---|---|---|
| JDK | 21 | `./mvnw` downloads Maven; no global Maven needed |
| Node | 22 with corepack, or 25+ | Node 25+ has no corepack: use `npx --yes pnpm@9` where this document says `corepack pnpm` |
| Docker | with Compose v2 | Needed for PostgreSQL, Mailpit and the Testcontainers integration tests |

Without Docker the unit tests run and the integration tests (`*IT`) are skipped, unless `-Dit.requireDocker=true` makes
a missing Docker an error (CI and the phase close use it).

## Machines

The facts about each machine the project is built on live here, not in a phase plan, so every phase and every machine
reads the same list.

| Machine | System and tools | What runs there |
|---|---|---|
| Work machine | Windows 11, Docker Desktop (WSL2, at least 8 GB for parallel Testcontainers builds), Java 21, Node 22, `gh`, Git Bash | Every check: unit and integration tests, the frontend checks, Playwright, the Docker image build. A phase closes and merges only here |
| Home Mac | macOS, Java 21, Node 22; no Docker (the owner's choice) | Unit tests and the frontend checks; integration tests are written but skipped. Features are committed as `Done (unverified: <check>)` and pushed on the phase branch; the work machine re-verifies them |
| Cloud machine | Linux, Docker started by hand (`dockerd`), Java 21, Node 22; outbound HTTPS only through an intercepting proxy | Every Maven and frontend check, Testcontainers, the compose stack and the end-to-end check. Not the plain image build (the build containers do not trust the proxy, so `mvnw`/`npm` cannot download) and not Playwright (no browser can be downloaded); the Phase 2 close built the image with a proxy-aware copy of the Dockerfile kept outside the repository |
| CI (GitHub Actions) | `ubuntu-24.04`, Temurin 21, Node 22, Docker | `ci.yml` on every push: backend `clean verify -Pcoverage -Dit.requireDocker=true`, Spotless, frontend checks, the compose files and `.env.example` check, the Playwright smoke test; on pushes of `main` and `feat/phase-*/build` the job `e2e` (the image from the plain Dockerfile, the Launch stack, the Playwright launch tests, the old-path and launch checks) |

Notes for the work machine:

- Git Bash rewrites container paths: put `MSYS_NO_PATHCONV=1` before `docker run`/`exec` commands that pass them.
- The Docker VM's clock runs 1-2 seconds away from the host's: integration tests take times from the application clock,
  never PostgreSQL's `now()`, and bounds on a duration leave a second of room.
- Tests that read POSIX file modes skip on its file system.
- In `frontend/` run `corepack pnpm <script>`; on a loaded machine pass `-- --maxWorkers=3` to `test`.

On every machine, start a session with `git fetch origin` and `git pull --ff-only` on the branch in use, and push before
stopping, so the other machine continues from the latest state.

## Start, stop, reset

```bash
docker compose -f deploy/compose.yml up -d --wait   # PostgreSQL + Mailpit; returns when both are healthy
docker compose -f deploy/compose.yml down           # stop; the data stays in the volume efz-pgdata
docker compose -f deploy/compose.yml down -v        # stop and delete the data (a clean database)
docker compose -f deploy/compose.yml ps             # state and health
```

The compose project is named `efz-platform`. The database, user and password are all `platform`: local only, not a
secret, never reused outside `deploy/compose.yml`. Mailpit catches every email; no real address receives mail locally.

## Commands

| Task | Command | Without corepack (Node 25+) |
|---|---|---|
| Run the app (profile `local`) | `(cd backend && ./mvnw spring-boot:run)` | same |
| One module's tests and the boundary tests | `(cd backend && ./mvnw clean verify -Dmodule=forum)` | same |
| Everything | `(cd backend && ./mvnw clean verify)` | same |
| Everything, Docker required | `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` | same |
| Format | `(cd backend && ./mvnw spotless:apply && ./mvnw spotless:check)` | same |
| OpenAPI types for the frontend | `sh scripts/gen-api.sh` | same (the script picks the available pnpm) |
| Frontend dev server | `cd frontend && corepack pnpm dev` | `npx --yes pnpm@9 dev` |
| Frontend checks | `corepack pnpm test`, `lint`, `typecheck`, `format:check`, `build` | `npx --yes pnpm@9 <script>` |

On a slow machine `corepack pnpm test` can fail with 5-second timeouts because Vitest starts one worker per core; run
`corepack pnpm test -- --maxWorkers=3` (all 213 tests pass that way on the Windows work machine).

## Ports

| Service | Host port | Container port | Notes |
|---|---|---|---|
| PostgreSQL | 5442 | 5432 | database `platform` |
| Mailpit SMTP | 1035 | 1025 | the app sends here |
| Mailpit UI | 8035 | 8025 | http://localhost:8035 |
| App | 8180 | | API, `/livez`, `/readyz` |
| Management | 8181 | | actuator, management port only |
| Vite dev server | 5183 | | proxies `/api`, `/media`, `/.well-known`, `/rss.xml`, `/sitemap.xml`, `/sitemap-index.xml` and `/robots.txt` to 8180 |
| Caddy (profile `app`) | 8443 | 443 | https://localhost:8443, self-signed certificate |

The ports avoid EduMng's (5432/5433, 1025/1026, 8025/8026, 8080-8090, 5173), so both projects run side by side.

## Variables

Every value of `application-local.yml` can be overridden by an environment variable. Every environment variable of `application*.yml` has a row here (checked at each phase close).

| Name | Default locally | Meaning |
|---|---|---|
| `PLATFORM_DB_URL` | `jdbc:postgresql://localhost:5442/platform?currentSchema=public` | JDBC URL |
| `PLATFORM_DB_USER` | `platform` | Database user |
| `PLATFORM_DB_PASSWORD` | `platform` | Database password |
| `SERVER_PORT` | `8180` | App port |
| `PLATFORM_MANAGEMENT_PORT` | `8181` | Management (actuator) port |
| `MAIL_HOST` | `localhost` | SMTP host |
| `MAIL_PORT` | `1035` | SMTP port (Mailpit) |
| `MAIL_DAILY_LIMIT` | `1000` | Emails per day the app may send; past it only account emails go (production default 90) |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | empty | SMTP credentials (Mailpit needs none; production: `resend` and the API key) |
| `MAIL_AUTH`, `MAIL_SSL` | `false` | `true` when the provider needs a login and TLS on connect (Resend, port 465) |
| `MAIL_FROM` | `no-reply@edgefromzero.dev` | `From` address of every email |
| `PLATFORM_NOTIFICATION_SENDER_INTERVAL` | `10000` | Milliseconds between two rounds of the email sender job; `0` switches it off |
| `PLATFORM_ADMIN_AUDIT_RETENTION_CRON` | `0 15 4 * * *` | Daily purge of audit-log rows past retention; `-` switches it off |
| `PLATFORM_ADMIN_AUDIT_RETENTION` | `P730D` | How long audit-log rows are kept (ISO-8601 duration) |
| `PLATFORM_NOTIFICATION_DELIVERY_CLEANUP_CRON` | `0 45 3 * * *` | Daily clean-up of sent deliveries older than 90 days; `-` switches it off |
| `APP_PUBLIC_URL` | `http://localhost:5183` | Public base URL used in links and emails |
| `SITE_BETA` | `true` | The site runs as the beta (`platform.site.beta`, `admin.facade.SiteProperties`, Phase 2 plan decision 43): `GET /api/v1/public/site` answers `beta` (the Beta badge), robots disallows everything (CMS-11) and Caddy sends `X-Robots-Tag: noindex`. Unset is `true`, the safe side |
| `BOOTSTRAP_ADMIN_EMAIL` | empty | Address of the first Administrator (`platform.identity.bootstrap-admin-email`, IDN-06). Used only while no live account holds ADMIN; creates the account `efz_admin` and an invitation link valid 7 days (`/accept-invitation`), sent by email. Empty switches it off |
| `CAPTCHA_PROVIDER` | `none` | Bot check of anonymous forms (`platform.captcha.provider`): `none` accepts every request; a provider needs an adapter and its keys (ADR 0012, not built yet) |
| `CHART_READER` | `none` | The journal's chart image reader (`platform.journal.chart-reader`, JRN-07, ADR 0019): `none` ("Read from image" says the reader is not available) or `tesseract` (OCR, the command-line program `tesseract` run by the app; production and the compose `app` profile). `tesseract` chosen but not on the `PATH` turns the reader off with one warning at start; any other value stops the start. See [The chart reader](#the-chart-reader) |
| `TRADING_REPO_URL` | `https://github.com/nguyenphamkhoi/edgefromzero-trading` | The trading repository a Post's Repo tag links to (`platform.content.trading-repo-url`, CMS-12): the public Post answers `repoUrl` = `<url>/tree/<url-encoded Repo tag>`. No trailing slash |
| `OG_INDEX_HTML_PATH` | `../frontend/dist/index.html` | The SPA's `index.html` the Open Graph routes `/posts/<slug>/` and `/forum/t/<n>/<slug>` fill with Open Graph tags (`platform.seo.index-html-path`, OPS-12, ADR 0013), and from MIG-03 the list and site pages of the old sitemap (`/`, `/posts/`, `/series/<slug>/`, `/topics/<slug>/`, `/gotchas/`, `/about/`, `/privacy/`, `/terms/`, `/subscribe/`, `/search/`, `/forum`) with their head tags and a canonical link (ADR 0034), read once at start-up, relative to `backend/`. Run `corepack pnpm build` in `frontend/` first; without the file the app starts, logs one warning and those routes answer `503`. The image and the compose `app` profile use `/app/web/index.html`, the build in the image. Check a preview there with `curl -k -A "facebookexternalhit/1.1" -H "Accept: text/html" https://localhost:8443/posts/<slug>/` |
| `FILE_STORAGE_ROOT` | `./.local/uploads` | Root of uploaded files (`platform.storage.root`), relative to `backend/`; `public/` is served at `/media`, `private/` never (ignored by git) |
| `TRUSTED_PROXY_HEADER` | empty | Header that carries the client IP behind a proxy (`CF-Connecting-IP` in production); empty uses the socket address. Never set it where clients reach the app directly |
| `PLATFORM_RATELIMIT_PER_SECOND` | `20` | Refill rate of each rate-limit bucket (per client IP and per account), requests per second |
| `PLATFORM_RATELIMIT_BURST` | `40` | Size of each rate-limit bucket (largest burst) |
| `BACKUP_STATUS_FILE`, `RESTORE_STATUS_FILE` | `/status/backup-status`, `/status/restore-status` | Status lines of the last backup and restore test (`<UTC time> backup\|restore <ok\|failed> <detail>`), read per request by the admin dashboard (ADM-03, `platform.admin.*`). Locally the files are usually absent: the dashboard shows `unknown`. Production sets them in `compose.prod.yml` (read-only mounts of `/opt/platform/backup-status` and `restore-status`), not in `.env` |
| `JWT_SIGNING_KEYS_DIR` | `./.local/keys` | Folder of the signing keys, relative to `backend/` (ignored by git) |
| `TOTP_ENCRYPTION_KEY` | generated | Base64 of 32 bytes that encrypts TOTP secrets (`platform.totp.encryption-key`). Unset with the `local` profile: a key is generated once into `TOTP_KEY_FILE` and reused. Unset anywhere else: the app does not start. Never commit a real key; production: `openssl rand -base64 32` (`deploy/prod/.env.example`) |
| `TOTP_KEY_FILE` | `./.local/totp.key` | Where the `local` profile keeps its generated key, relative to `backend/` (ignored by git). Deleting it makes every local TOTP secret unreadable: turn TOTP off in the database (`DELETE FROM identity.totp_factors`) |
| `JWT_ACTIVE_KID` | `dev-1` | Kid of the active signing key; a new kid rotates the previous key to retiring |
| `platform.identity.refresh-race-window` | `PT10S` | Property in `application.yml`: a used refresh token shown again within this time is a second tab (`401 REFRESH_TOKEN_INVALID`); later it ends the session (`TOKEN_REUSED`) |
| `platform.identity.token-cleanup-cron` | `0 15 * * * *` | Property in `application.yml`: hourly job `identity.token-cleanup`; `-` switches it off (tests) |
| `platform.identity.exports-cron` | `0 * * * * *` | Property in `application.yml`: every-minute job `identity.exports` that builds requested data exports; `-` switches it off (tests). The ZIP is built into a temp file in the JVM temp directory, then stored under `private/identity/exports/` |
| `PLATFORM_IDENTITY_DELETION_GRACE` | `P7D` | Property `platform.identity.deletion-grace`: how long an account waits between the deletion request and its deletion (ISO-8601 duration); a login in that time cancels it |
| `platform.identity.totp-recent-login` | `PT10M` | Property in `application.yml` (IDN-09): the newest session an account without a password (OAuth only) may have to start two-factor setup; an older one answers `403 RECENT_LOGIN_REQUIRED` |
| `platform.identity.deletion-recent-login` | `PT10M` | Property in `application.yml` (IDN-13): the newest session an account without a password (OAuth only) may have to request its deletion; an older one answers `403 RECENT_LOGIN_REQUIRED` |
| `platform.identity.deletions-cron` | `0 0 * * * *` | Property in `application.yml`: hourly job `identity.deletions` that executes due account deletions (50 per run); `-` switches it off (tests) |
| `platform.identity.trust-levels-cron` | `0 30 2 * * *` | Property in `application.yml`: nightly job `identity.trust-levels` (02:30 UTC) that recomputes trust levels 0–2 from forum activity with the thresholds of the site settings (IDN-15); `-` switches it off (tests) |
| `platform.content.publish-scheduled-cron` | `0 * * * * *` | Property in `application.yml`: every-minute job `content.publish-scheduled` that publishes due Scheduled Posts (100 per run); `-` switches it off (tests) |
| `platform.seo.sitemap-max-urls` | `50000` | Property in `application.yml` (CMS-11): the most URLs `/sitemap.xml` lists, 1 to 50 000 (the sitemaps.org limit); the fixed pages, Posts, Series, Topics and forum Categories come first, the newest Threads fill the rest |
| `platform.content.view-rollup-cron` | `0 5 * * * *` | Property in `application.yml`: hourly job `content.view-rollup` that moves raw post views of earlier UTC days into daily totals and deletes past salts (CMS-13); `-` switches it off (tests) |
| `PLATFORM_EVENTS_RELAY_INTERVAL` | `1000` | Milliseconds between two outbox relay rounds; `0` switches them off |
| `PLATFORM_EVENTS_CLEANUP_CRON` | `0 30 3 * * *` | Daily event clean-up; `-` switches it off |
| `OAUTH_FAKE_ENABLED` | `false` | `true` turns on the local fake OAuth provider (IDN-08, `platform.oauth.fake.enabled`): "Continue with Fake" on `/login` and `/register`, three test identities (`alice@fake.test`, `bob@fake.test` verified, `eve@fake.test` not verified, which is refused). The app refuses to start with it unless `APP_PUBLIC_URL` starts with `http://localhost`; never set it in production |
| `OAUTH_GOOGLE_CLIENT_ID`, `OAUTH_GOOGLE_CLIENT_SECRET` | empty | Google OAuth client (W8); the Google button appears only when the id is set. Redirect URI `APP_PUBLIC_URL/api/v1/auth/oauth/google/callback` |
| `OAUTH_GITHUB_CLIENT_ID`, `OAUTH_GITHUB_CLIENT_SECRET` | empty | GitHub OAuth app (W9); same rule. Redirect URI `APP_PUBLIC_URL/api/v1/auth/oauth/github/callback` |

`backend/.local/` is ignored by git. The development signing key `dev-1` is generated on first start into
`backend/.local/keys/` (local profile only; any other profile stops the start when the file is missing). The first
Administrator comes from `BOOTSTRAP_ADMIN_EMAIL` (see the table): at the start, while no Administrator exists, the app
creates the account `efz_admin` (or adds ADMIN to the live account with that address) and emails an invitation link;
Mailpit shows it locally.

## Logging in with the fake provider

Start the app with `OAUTH_FAKE_ENABLED=true ./mvnw spring-boot:run` (from `backend/`) and the Vite server (`corepack pnpm dev`),
open `http://localhost:5183/login` and press "Continue with Fake": the app's own page lists the test identities; picking
one returns to `/auth/complete` and logs in. A first visit creates a Member account (handle from the address, no password);
an account that already has the identity's address is linked instead. The identity `eve@fake.test` has an unverified
address: it is refused, like any provider address that is not verified. The same flow runs in the integration tests
(`OAuthLoginIT`), with the real HTTP calls between the app and its fake provider on the test server's port.

## The chart reader

"Read from image" (JRN-07) reads the symbol, timeframe, side, prices and time from a screenshot with OCR (optical
character recognition: reading the text in a picture), here the program `tesseract`. The values only pre-fill empty
fields of the trade form and the open dialog, each marked until confirmed; nothing is stored. Locally the reader is off
(`CHART_READER=none`). To try it:

```bash
sudo apt-get install tesseract-ocr tesseract-ocr-eng   # Debian/Ubuntu; macOS: brew install tesseract
tesseract --version
(cd backend && CHART_READER=tesseract ./mvnw spring-boot:run)   # the log says "Chart reader: tesseract"
```

Then open a trade, "Edit" (or "Open" on a planned trade), and press "Read from image" on a screenshot file. The compose
`app` profile sets `CHART_READER=tesseract`, since the image installs it. The tests: `ChartTextParserTest` reads recorded
OCR texts (`backend/src/test/resources/journal/chart-reading/`); `TesseractChartImageReaderIT` runs the real program and
is skipped where it is not installed; `TesseractChartImageReaderTest` drives the process handling with a shell script in
its place. One OCR process runs at a time (20-second limit); a second request waits up to 5 seconds, then answers
`429 CHART_READER_BUSY`.

## Production stack locally

Two ways to run the image (`backend/Dockerfile`, built from the repository root) behind Caddy. Both need Docker and a
self-signed certificate for `localhost` in the ignored `deploy/prod/certs/`:

```bash
mkdir -p deploy/prod/certs
openssl req -x509 -newkey rsa:2048 -nodes -days 365 -subj "/CN=localhost" -addext "subjectAltName=DNS:localhost" \
  -keyout deploy/prod/certs/origin.key -out deploy/prod/certs/origin.pem
```

**1. The compose profile `app`** (uses `deploy/compose.yml`, its PostgreSQL and Mailpit, fixed local-only values):

```bash
docker compose -f deploy/compose.yml --profile app up -d --build --wait   # keys-init, web-init, app, caddy
curl -k https://localhost:8443/api/v1/public/auth/providers                # the API through Caddy: the list of configured login providers
docker compose -f deploy/compose.yml --profile app down                    # -v also deletes the volumes
```

**2. The production file** (`deploy/prod/compose.prod.yml`, as on the VPS, ports 80 and 443; stop other users of them):

```bash
docker build -f backend/Dockerfile -t ghcr.io/nguyenphamkhoi/edgefromzero-platform:local .
cat > deploy/prod/.env <<'EOF2'
DOMAIN=localhost
IMAGE_TAG=local
SITE_BETA=true
APP_PUBLIC_URL=https://localhost
POSTGRES_PASSWORD=local-only
TOTP_ENCRYPTION_KEY=bG9jYWwtb25seS10b3RwLWtleS0wMTIzNDU2Nzg5MDE=
JWT_ACTIVE_KID=local-1
MAIL_HOST=localhost
MAIL_PORT=1025
EOF2
P="docker compose -f deploy/prod/compose.prod.yml --env-file deploy/prod/.env"
I=ghcr.io/nguyenphamkhoi/edgefromzero-platform:local
docker run --rm -v platform_keys:/keys $I generate-signing-key local-1   # once; plain docker run, as on the VPS
docker run --rm -v platform_web:/srv/web $I copy-web /srv/web            # the SPA into the web volume
$P up -d --wait
curl -kI https://localhost/            # the SPA, with X-Robots-Tag: noindex, nofollow
curl -k https://localhost/api/v1/public/auth/providers
docker stats --no-stream               # memory after the first page load
$P down
```

Not `$P run -v platform_keys:/keys app …`: Docker Compose 5 keeps the service's read-only `keys` mount over the `-v`
one, so the key cannot be written ("The signing key file /keys/local-1.pem cannot be written"). The two status files
the app mounts (`backup-status`, `restore-status`) are created next to `compose.prod.yml` by `deploy.sh`; locally,
create them first (`touch deploy/prod/backup-status deploy/prod/restore-status`) and delete them after `$P down`
(they are not ignored by git, and the image build would copy them), or Docker creates directories in their place.

On Windows with Git Bash, set `MSYS_NO_PATHCONV=1` before these commands: otherwise Git Bash rewrites container paths such as
`/srv/web` or `/keys` into `C:/...`. `curl -k https://localhost/api/v1/public/auth/providers` answers `200 []` (no provider configured); any
other `/api/v1/public/...` URL (for example `/api/v1/public/members/nobody`) shows that Caddy reaches the app.

Image commands: `docker run --rm <image> deploy-files | tar -t` lists the deploy files; `generate-signing-key <kid>
[--if-missing]`, `copy-web <dir>` and `deploy-files` are the entrypoint's other commands. Caddy redirects `http` to
`https` on the default port 443, so with the profile `app` open `https://localhost:8443` directly.

**Old paths (MIG-02).** With either stack up, `sh deploy/prod/test/check-old-paths.sh https://localhost --insecure`
(`https://localhost:8443` for the profile `app`) asserts how the old site's addresses answer: `/pagefind/*` `410`, the old
sitemap parts `301 /sitemap.xml`, `<path>/index.html` `301 <path>/`, `/posts/<n>/` `301 /posts/?page=<n>`, `/series/` and
`/topics/` `301 /posts/`, and every line of `deploy/prod/old-site-redirects.caddy` its own `301`, each to a page that
answers `200` (one hop); it stops at the first difference with exit `1`. `--redirects <file>` checks another file;
`sh deploy/prod/test/check-old-paths.sh --lint-only` checks only the file's format (no request). The redirect file is
mounted next to the Caddyfile (both compose files), so a changed line needs `docker compose … restart caddy`. Its tests:
`node --test 'scripts/compare-urls/**/*.test.mjs'` (`old-site-redirects.test.mjs`).

## Backups locally

The backup scripts (`deploy/backup/`, OPS-11) run against a fake S3 server while no R2 bucket exists (W6). It needs node,
curl and openssl; no Docker:

```bash
node deploy/backup/test/fake-s3.mjs --port 9090 --root /tmp/fake-s3 &       # PUT, GET, HEAD, DELETE, list, copy
export R2_ENDPOINT=http://127.0.0.1:9090 R2_ACCESS_KEY_ID=fake-access-key R2_SECRET_ACCESS_KEY=local-only \
  R2_BUCKET=edgefromzero-backups BACKUP_PASSPHRASE=local-only
sh deploy/backup/backup.sh --dry-run          # configuration, listing, retention and the keys it would write; writes nothing
sh deploy/backup/test/upload-test.sh          # encrypt, put, list, get, decrypt, copy, retention, wrong passphrase
sh deploy/backup/test/restore-status-test.sh  # restore-test.sh writes its status line (PostgreSQL tools and mail stubbed)
kill %1                                       # stop the fake server
```

The full run needs Docker: the stack of "Production stack locally" (profile `app`) must be up, then the backup image
reaches a fake server that runs in a container on the same network (the script listens on 127.0.0.1 unless given `--host`,
and a container cannot reach a server bound to the host's loopback; on Windows `host.docker.internal` is blocked as well):

```bash
docker build -t efz-backup deploy/backup
docker run -d --name fakes3 --network efz-platform_default -v "$PWD/deploy/backup/test/fake-s3.mjs:/f/fake-s3.mjs:ro" \
  -v /tmp/fake-s3:/data node:22-alpine node /f/fake-s3.mjs --host 0.0.0.0 --port 9090 --root /data
B="docker run --rm --network efz-platform_default -e PGPASSWORD=platform -e PGHOST=postgres \
  -e R2_ENDPOINT=http://fakes3:9090 -e R2_ACCESS_KEY_ID=fake-access-key -e R2_SECRET_ACCESS_KEY=local-only \
  -e R2_BUCKET=edgefromzero-backups -e BACKUP_PASSPHRASE=local-only -e BACKUP_REPORT_EMAIL=owner@example.test \
  -e MAIL_HOST=mailpit -e MAIL_PORT=1025 -v efz-keys:/keys:ro -v efz-uploads:/data/uploads:ro -v /tmp/efz-status:/status"
mkdir -p /tmp/efz-status && chmod 777 /tmp/efz-status
$B efz-backup backup.sh && cat /tmp/efz-status/backup-status
$B efz-backup restore-test.sh && cat /tmp/efz-status/restore-status   # counts equal; the mail "Restore test passed" is in Mailpit (http://localhost:8035)
docker rm -f fakes3                             # stop the fake server
```

## Launch stack

The production compose file with the e2e override (`deploy/e2e/compose.e2e.yml`) and its test-only values
(`deploy/e2e/e2e.env`): Mailpit as the mail server, `DOMAIN=localhost`, `SITE_BETA=true`, the bootstrap Administrator
`admin@e2e.test`, a self-signed pair in the ignored `deploy/e2e/certs/`. The CI job `e2e` runs the same commands. Needs
Docker; on Windows put `MSYS_NO_PATHCONV=1` before them.

```bash
docker build -f backend/Dockerfile -t ghcr.io/nguyenphamkhoi/edgefromzero-platform:e2e .
sh deploy/e2e/stack.sh up                       # pair (once), signing key, SPA, then up --wait: https://localhost
sh deploy/e2e/stack.sh compose logs app         # any other compose command on the stack
sh deploy/e2e/stack.sh down                     # stops it and deletes its volumes
```

Ports 443 (Caddy) and 8025 (Mailpit's API) by default; when they are taken, move them for every command:
`export E2E_HTTPS_PORT=18443 E2E_MAILPIT_PORT=18025 APP_PUBLIC_URL=https://localhost:18443` (and use that base below).
`E2E_PROJECT` (default `efz-e2e`) names the compose project, so the stack never touches the `platform` volumes of
"Production stack locally".

**Launch tests** (Playwright, MIG-05): need a fresh stack (the setup accepts the bootstrap Administrator's invitation) and
a browser (`corepack pnpm exec playwright install chromium` once):

```bash
cd frontend
E2E_BASE_URL=https://localhost E2E_MAILPIT_URL=http://localhost:8025 corepack pnpm exec playwright test --project launch
corepack pnpm exec playwright test --project launch --list   # without a browser: the tests compile and are found
```

**Launch check**: `sh deploy/prod/test/check-launch.sh https://localhost --insecure` checks the security headers (the
exact CSP of the Caddyfile, no `Server`, `X-Robots-Tag` while beta, `noindex` on `/preview`), that `/actuator/health` and
`/v3/api-docs` are not served, that the sixth failed login of an unknown address answers `429` with `Retry-After`, and
that the privacy page is no longer the placeholder (fails until W15; `--privacy-warn-only` makes it a warning;
`--expect-indexing` after the cut-over). Run it after the launch tests: its failed logins block logins from this machine
for 15 minutes. The maintenance page: `sh deploy/e2e/stack.sh compose stop app`, then
`curl -kI -H 'Accept: text/html' https://localhost/` answers `503` with `Retry-After: 60`; `compose start app` again.

**Restore drill** (DEPLOYMENT.md §9): `sh deploy/backup/test/restore-drill.sh` with the stack up. It builds the backup
image from `deploy/backup` (or uses `BACKUP_IMAGE`), starts the fake S3 target in a container on the stack's network,
backs the stack up, restores into the compose project `efz-drill` with empty volumes, compares the row counts, starts the
app there and prints the times; it removes the drill project and the fake target at the end (`KEEP_DRILL=1` keeps the
project). On the cloud machine the backup image cannot be built (its Alpine mirror is blocked): pass a locally built
substitute with the same scripts and tools as `BACKUP_IMAGE`.

## Cut-over rehearsal

The settings of DEPLOYMENT.md §10 on the Launch stack, with `localhost` as the apex and `www.localhost` and
`beta.localhost` as the redirect hosts (curl resolves every `*.localhost` name to this machine; `--resolve` below makes
it explicit). The Caddy variable `REDIRECT_HOSTS` (MIG-06) lists the hosts, separated by spaces, that answer every request
with `301 https://<DOMAIN><same path and query>`; unset or empty, the compose files pass the inert `redirect.invalid`.
A variable of the shell wins over `deploy/e2e/e2e.env`:

```bash
sh deploy/e2e/stack.sh down                       # a fresh stack
SITE_BETA=false REDIRECT_HOSTS="www.localhost beta.localhost" sh deploy/e2e/stack.sh up
curl -skI --resolve www.localhost:443:127.0.0.1 'https://www.localhost/posts/x/?page=2'   # 301, location: https://localhost/posts/x/?page=2
curl -skI --resolve beta.localhost:443:127.0.0.1 https://beta.localhost/x                 # 301, location: https://localhost/x
curl -skI -H 'Accept: text/html' https://localhost/                                        # 200, no X-Robots-Tag
curl -sk https://localhost/robots.txt                                                      # Allow: /, Sitemap: https://localhost/sitemap.xml
```

Then publish or import a few posts (the feed needs items: the close imports the fixture bundle, Phase 4 plan §6) and
run the cut-over check against a copy of the old site that matches them (the close uses the fixture old site of its URL
comparison step):

```bash
sh scripts/check-cutover.sh https://localhost <old base> --insecure
```

It prints one line per check (URL comparison, feed, three post pages, the two redirect hosts, robots, `X-Robots-Tag`,
then the launch check with `--expect-indexing`) and exits `0` only when all pass, `1` otherwise, `2` on a usage error.
The comparison report is kept in `$TMPDIR` (path printed). The launch check's failed logins block logins from this
machine for 15 minutes. The redirect target names no port (`https://localhost/…`), so rehearse on port 443. Stop with
`sh deploy/e2e/stack.sh down`. The script's tests (local stand-ins, no Docker): `node --test
scripts/check-cutover/test/*.test.mjs`.

## Mailpit

Open http://localhost:8035 to read every email the app sent (verification, reset, invitation). Messages are kept in
memory and vanish when the container restarts.

## Troubleshooting

- **Port already taken**: another process uses 5442, 1035, 8035, 8180, 8181 or 5183. Find it with `lsof -i :5442`, stop it
  or override the port (`SERVER_PORT`, `PLATFORM_MANAGEMENT_PORT`).
- **A stale volume** (the schema or the password no longer matches): `docker compose -f deploy/compose.yml down -v`, then
  `up -d --wait`. This deletes the local data.
- **`up -d --wait` times out**: `docker compose -f deploy/compose.yml logs postgres mailpit`.
- **No Docker**: integration tests are skipped; run them on a machine with Docker, or rely on CI.
- **The app cannot connect**: check `docker compose -f deploy/compose.yml ps` shows both services `healthy` and that
  `spring-boot:run` runs with the `local` profile (the log line "The following 1 profile is active: local").
- **`FATAL: sorry, too many clients already` in a full `clean verify`**: every cached Spring context of the integration
  tests holds its own pools; `PostgresTestBase` starts its container with `max_connections=500`. A different test database
  needs the same setting.
- **Windows (Git Bash)**: see [Machines](#machines) (`MSYS_NO_PATHCONV=1`, the Docker VM's clock).
