# OPS-07 — Docker image and production compose

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | deploy (+ backend `Dockerfile` and entrypoint) |
| Status | Done |
| Depends on | OPS-03, OPS-04, IDN-17 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-07 |

## 1. Goal

One image carries the whole platform (the jar and the SPA build), and one compose file runs it behind Caddy with
PostgreSQL on the VPS; the same files start locally with `DOMAIN=localhost`, and the local compose gets its `app`
profile.

## 2. API

—

## 3. Rules and acceptance criteria

- [x] One multi-stage image (frontend build → jar → JRE 21 runtime with `tesseract-ocr`, non-root user, health check on
      `/livez`); `deploy/prod/compose.prod.yml` with caddy, app, postgres, memory limits; `Caddyfile` with the Origin CA
      certificate, SPA fallback, `/api`, `/rss.xml`, `/sitemap.xml`, `/robots.txt`, `/.well-known/jwks.json` → app,
      `/media` from the volume, security headers, `noindex` while beta; started locally with `DOMAIN=localhost` and
      `docker stats` recorded
- [x] (From OPS-04, plan decision 13) `deploy/compose.yml` profile `app` adds the app image and Caddy
- [x] `backend/Dockerfile`, built from the repository root (`docker build -f backend/Dockerfile .`), with a root
      `.dockerignore` (`.git`, `node_modules`, `target`, `dist`, `.local`, `docs`): stage `web` (Node 22, `corepack pnpm
      install --frozen-lockfile`, `corepack pnpm build`), stage `jar` (Temurin 21 JDK, `./mvnw -B -DskipTests package`,
      the POM and wrapper copied first for the dependency layer; CI has run the tests), stage `runtime` (Temurin 21 JRE
      on Ubuntu, `tesseract-ocr tesseract-ocr-eng curl` with `--no-install-recommends`); every base image pinned to a
      full version tag (derived, CODING_RULES → Git and delivery)
- [x] Runtime layout: `/app/app.jar`, the SPA build in `/app/web`, the deploy files (`deploy/prod/*`, and
      `deploy/backup/` once OPS-11 exists) in `/app/deploy`; `/data/uploads` and `/keys` created and owned by user `app`
      (uid 10001), so new named volumes inherit the owner; `USER app`; `EXPOSE 8080`; `HEALTHCHECK` `curl -fsS
      http://localhost:8080/livez` (start period 90 s) (derived)
- [x] `backend/docker/entrypoint.sh` (POSIX `sh`): no argument or `app` → `exec java -jar /app/app.jar` with
      `JAVA_TOOL_OPTIONS` from the environment; `generate-signing-key <kid> [--if-missing]` → IDN-17's
      `GenerateSigningKey` into `JWT_SIGNING_KEYS_DIR` (`--if-missing` exits 0 when the file exists); `copy-web <dir>` →
      replaces the content of `<dir>` with `/app/web` (new files first, then old ones removed); `deploy-files` → a tar
      of `/app/deploy` on stdout (used by OPS-08's `deploy.sh`) (derived)
- [x] `deploy/prod/compose.prod.yml`: project `name: platform`; `postgres` (`postgres:16.x-alpine` pinned, database and
      user `platform`, `POSTGRES_PASSWORD` from `.env`, volume `pgdata`, `pg_isready` health check, `mem_limit: 1g`, no
      published port); `app` (`ghcr.io/nguyenphamkhoi/edgefromzero-platform:${IMAGE_TAG}`, `mem_limit: 1536m`,
      `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=70`, waits for a healthy `postgres`, volumes `uploads:/data/uploads`,
      `keys:/keys:ro`, no published port, management port 8081 neither published nor proxied); `caddy`
      (`caddy:2.x-alpine` pinned, the only published ports `80` and `443`, `mem_limit: 256m`, volumes `web`, `uploads`
      read-only, `caddy-data`, `./Caddyfile`, `${CERTS_DIR:-./certs}` read-only); named volumes `pgdata`, `uploads`,
      `keys`, `web`, `caddy-data` (ADR 0016) (derived)
- [x] The app's environment is listed variable by variable (never `env_file: .env`, so the backup passphrase and R2 keys
      never reach the app): `SPRING_DATASOURCE_URL=jdbc:postgresql://postgres:5432/platform?currentSchema=public`,
      `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SERVER_PORT=8080`, `MANAGEMENT_SERVER_PORT=8081`,
      `APP_PUBLIC_URL`, `SITE_BETA`, `FILE_STORAGE_ROOT=/data/uploads`, `JWT_SIGNING_KEYS_DIR=/keys`, `JWT_ACTIVE_KID`,
      `TOTP_ENCRYPTION_KEY`, `TRUSTED_PROXY_HEADER`, the `MAIL_*` variables, `MAIL_DAILY_LIMIT`,
      `BOOTSTRAP_ADMIN_EMAIL`, the `OAUTH_*` variables; OPS-08's `.env.example` lists each (derived)
- [x] `deploy/prod/Caddyfile`: site `{$DOMAIN}` with `tls /certs/origin.pem /certs/origin.key`; `encode zstd gzip`;
      `/api/*`, `/rss.xml`, `/sitemap.xml`, `/robots.txt`, `/.well-known/jwks.json` → `reverse_proxy app:8080` (the last
      three answer `404` until Phase 2 builds them); request bodies on `/api/*` ≤ 12 MB; `handle_path /media/*` → `root
      /srv/uploads/public`, `file_server` without browse, `Cache-Control: public, max-age=31536000, immutable` (plan
      decision 33: Caddy serves `/media` in production); everything else: `root /srv/web`, `try_files {path}
      /index.html`, `file_server`, `/assets/*` immutable for a year, `index.html` `no-cache` (derived)
- [x] Security headers on every answer (ARCHITECTURE §7.3): `Strict-Transport-Security max-age=31536000`,
      `X-Content-Type-Options nosniff`, `Referrer-Policy strict-origin-when-cross-origin`, a `Content-Security-Policy`
      with `default-src 'self'`, `img-src 'self' https://i.ytimg.com data: blob:`, `frame-src
      https://www.youtube-nocookie.com`, `style-src 'self' 'unsafe-inline'` (Ant Design's runtime styles), `script-src
      'self'`, `frame-ancestors 'none'`, `base-uri 'self'`, `form-action 'self'`; `-Server`; `X-Robots-Tag "noindex,
      nofollow"` when `{env.SITE_BETA}` is `true` (an expression matcher) (derived)
- [x] Production compose locally (work machine): an image built as `…:local`, a self-signed pair for `localhost` made
      with `openssl req -x509` into the ignored `deploy/prod/certs/`, an ignored `deploy/prod/.env` with
      `DOMAIN=localhost`, `IMAGE_TAG=local`, `SITE_BETA=true`; `generate-signing-key local-1` run once; then
      `https://localhost` serves the SPA, `/api/v1/public/auth/providers` answers, `X-Robots-Tag` present; `docker stats
      --no-stream` after the first page load recorded in the Result (plan §6 step 15). The steps go into
      LOCAL_DEVELOPMENT.md, section "Production stack locally" (derived)
- [x] `deploy/compose.yml` profile `app`: `app` built from the repository root with `backend/Dockerfile`, pointed at the
      compose `postgres` and `mailpit` services, `APP_PUBLIC_URL=https://localhost:8443`, a fixed local-only
      `TOTP_ENCRYPTION_KEY` written in the file (like the local database password, not a secret); one-shot `keys-init`
      (`generate-signing-key local-1 --if-missing`) and `web-init` (`copy-web /srv/web`) services; `caddy` with
      `deploy/prod/Caddyfile`, `DOMAIN=localhost`, the self-signed pair, host port `8443` (outside EduMng's ports, plan
      decision 32) (derived)
- [x] `.gitignore`: `deploy/prod/.env`, `deploy/prod/certs/` (derived)
- [x] Checks (plan §10). On this Mac: `sh -n backend/docker/entrypoint.sh`, the YAML parse of both compose files with
      `ruby`, a read-through of the Caddyfile against these criteria. Need Docker (→ `Done (unverified: Docker)` here,
      verified on the work machine): the image build, `caddy validate` (in the pinned `caddy` image), `up` of both
      compose files, the `curl` checks of plan §6 step 15 and `docker stats` (derived)

## 4. Data and events

—

## 5. Security

Non-root runtime, no secret in the image or its build arguments; the app container gets only its own variables; the
certificate key and `.env` are mounted from the host, mode 600 (DEPLOYMENT §6, §7). Actuator stays on 8081, unreachable
from Caddy. PostgreSQL publishes no port.

## 6. Frontend

—

## 7. Result

Built in lite mode (slices D1 and D2); verified on the work machine, see the last lines.

**Files:** `backend/Dockerfile`, `backend/docker/entrypoint.sh`, `.dockerignore`, `deploy/prod/compose.prod.yml`,
`deploy/prod/Caddyfile`, the profile `app` in `deploy/compose.yml` (services `keys-init`, `web-init`, `app`, `caddy`;
volumes `efz-keys`, `efz-web`, `efz-uploads`, `efz-caddy-data`; Caddy on host port 8443), `docs/LOCAL_DEVELOPMENT.md`
("Production stack locally", ports). `.gitignore` already held `.env` and `certs/` (checked with `git check-ignore`).
No Java, no `application.yml` change.

**Ran on this Mac:** `sh -n backend/docker/entrypoint.sh` (ok); YAML parse of both compose files with `ruby` (ok); the
entrypoint's `generate-signing-key k --if-missing` with an existing file (exit 0, nothing written) and an unknown command
(exit 2); a read-through of the Caddyfile against the criteria.

**Deviations:**
- `generate-signing-key ... --if-missing` is handled in the entrypoint (file exists, exit 0), because IDN-17's
  `GenerateSigningKey` takes exactly one argument and Java code was out of scope. The class runs through
  `PropertiesLauncher` with `-Dloader.main`.
- `/srv/web` is created and owned by `app` in the image too (a new `web` volume mounted there must be writable by `copy-web`).
- The app is configured with `SPRING_DATASOURCE_*`, `SERVER_PORT` and `MANAGEMENT_SERVER_PORT` as the spec lists; they
  override `PLATFORM_DB_*` and `PLATFORM_MANAGEMENT_PORT` of `application.yml` through Spring's property order.
- `TOTP_ENCRYPTION_KEY`, `BOOTSTRAP_ADMIN_EMAIL` and `OAUTH_*` are passed already; the app ignores them until IDN-09,
  IDN-06 and IDN-08 read them. The `OAUTH_*` names (`OAUTH_GOOGLE_*`, `OAUTH_GITHUB_*`) are a guess: IDN-08 and OPS-08's
  `.env.example` must match them.
- Pinned versions chosen: `node:22.12.0-bookworm-slim`, `eclipse-temurin:21.0.5_11-jdk-noble` / `-jre-noble`,
  `postgres:16.4-alpine` (as `deploy/compose.yml`), `caddy:2.8.4-alpine`. Compose files carry no `version` key.
- Caddyfile keeps Caddy's default `http` to `https` redirect (port 80 is published); locally it points to port 443.

**Unverified: Docker** (run on the work machine, then fill the `docker stats` numbers here):
- `docker build -f backend/Dockerfile -t ghcr.io/nguyenphamkhoi/edgefromzero-platform:local .`
- `docker run --rm -v $PWD/deploy/prod/Caddyfile:/etc/caddy/Caddyfile:ro -e DOMAIN=localhost -e SITE_BETA=true caddy:2.8.4-alpine caddy validate --config /etc/caddy/Caddyfile`
- `docker compose -f deploy/compose.yml --profile app up -d --build --wait`, then `curl -k https://localhost:8443/api/v1/public/auth/providers`
  and `curl -kI https://localhost:8443/` (`X-Robots-Tag` present)
- the production-file steps of LOCAL_DEVELOPMENT.md "Production stack locally" and `docker stats --no-stream`
- the image's health check (`docker inspect --format '{{.State.Health.Status}}'`), `copy-web` and `deploy-files | tar -t`.

- Verified 2026-12-10 on the work machine (Windows, Docker): image build (440 MB; user `app`, health check on `/livez`, `deploy-files | tar -t` lists `backup/`, unknown command exits 2); `caddy validate` in `caddy:2.8.4-alpine` with `DOMAIN=localhost SITE_BETA=true` and the self-signed pair mounted: "Valid configuration" (without `/certs` it cannot load the `tls` files); `copy-web` into a volume (new files copied, stale files and folders removed); `compose.yml --profile app up -d --build --wait` exit 0, app `healthy`, `https://localhost:8443/` 200 with `X-Robots-Tag: noindex, nofollow`, the security headers and CSP, `/.well-known/jwks.json` 200 (the key `local-1`), `POST /api/v1/auth/login` 401 `INVALID_CREDENTIALS` through Caddy; `curl -k .../api/v1/public/auth/providers` answers `404` from the app because IDN-08 is not built yet (any other public URL proves the proxy); `compose.prod.yml` steps of LOCAL_DEVELOPMENT: `up -d --wait` healthy, `https://localhost/` 200 with `X-Robots-Tag`, `http://` 308 to `https://`, port 8081 not reachable. `docker stats --no-stream` after the first page load (production file, with its limits): caddy 15.8 MiB / 256 MiB, app 336 MiB / 1.5 GiB, postgres 42.9 MiB / 1 GiB (profile `app`: app 503 MiB, caddy 14 MiB, postgres 45 MiB, mailpit 6 MiB, no limits).
- Fixes found by the run: `deploy/compose.yml` `caddy` now waits for `web-init` with `service_completed_successfully` (and `app` `service_healthy`), because `up --wait` failed with "container web-init exited (0)"; `deploy/prod/compose.prod.yml` listed `BOOTSTRAP_ADMIN_EMAIL` twice (a YAML error after the IDN-06 merge), the second line is removed; LOCAL_DEVELOPMENT's `generate-signing-key` step needs `-v platform_keys:/keys` (the service mounts `keys` read-only) and a Windows note on `MSYS_NO_PATHCONV=1`.
