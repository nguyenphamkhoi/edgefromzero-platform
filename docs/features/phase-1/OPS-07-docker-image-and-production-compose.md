# OPS-07 — Docker image and production compose

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | deploy (+ backend `Dockerfile` and entrypoint) |
| Status | Planned |
| Depends on | OPS-03, OPS-04, IDN-17 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-07 |

## 1. Goal

One image carries the whole platform (the jar and the SPA build), and one compose file runs it behind Caddy with
PostgreSQL on the VPS; the same files start locally with `DOMAIN=localhost`, and the local compose gets its `app`
profile.

## 2. API

—

## 3. Rules and acceptance criteria

- [ ] One multi-stage image (frontend build → jar → JRE 21 runtime with `tesseract-ocr`, non-root user, health check on
      `/livez`); `deploy/prod/compose.prod.yml` with caddy, app, postgres, memory limits; `Caddyfile` with the Origin CA
      certificate, SPA fallback, `/api`, `/rss.xml`, `/sitemap.xml`, `/robots.txt`, `/.well-known/jwks.json` → app,
      `/media` from the volume, security headers, `noindex` while beta; started locally with `DOMAIN=localhost` and
      `docker stats` recorded
- [ ] (From OPS-04, plan decision 13) `deploy/compose.yml` profile `app` adds the app image and Caddy
- [ ] `backend/Dockerfile`, built from the repository root (`docker build -f backend/Dockerfile .`), with a root
      `.dockerignore` (`.git`, `node_modules`, `target`, `dist`, `.local`, `docs`): stage `web` (Node 22, `corepack pnpm
      install --frozen-lockfile`, `corepack pnpm build`), stage `jar` (Temurin 21 JDK, `./mvnw -B -DskipTests package`,
      the POM and wrapper copied first for the dependency layer; CI has run the tests), stage `runtime` (Temurin 21 JRE
      on Ubuntu, `tesseract-ocr tesseract-ocr-eng curl` with `--no-install-recommends`); every base image pinned to a
      full version tag (derived, CODING_RULES → Git and delivery)
- [ ] Runtime layout: `/app/app.jar`, the SPA build in `/app/web`, the deploy files (`deploy/prod/*`, and
      `deploy/backup/` once OPS-11 exists) in `/app/deploy`; `/data/uploads` and `/keys` created and owned by user `app`
      (uid 10001), so new named volumes inherit the owner; `USER app`; `EXPOSE 8080`; `HEALTHCHECK` `curl -fsS
      http://localhost:8080/livez` (start period 90 s) (derived)
- [ ] `backend/docker/entrypoint.sh` (POSIX `sh`): no argument or `app` → `exec java -jar /app/app.jar` with
      `JAVA_TOOL_OPTIONS` from the environment; `generate-signing-key <kid> [--if-missing]` → IDN-17's
      `GenerateSigningKey` into `JWT_SIGNING_KEYS_DIR` (`--if-missing` exits 0 when the file exists); `copy-web <dir>` →
      replaces the content of `<dir>` with `/app/web` (new files first, then old ones removed); `deploy-files` → a tar
      of `/app/deploy` on stdout (used by OPS-08's `deploy.sh`) (derived)
- [ ] `deploy/prod/compose.prod.yml`: project `name: platform`; `postgres` (`postgres:16.x-alpine` pinned, database and
      user `platform`, `POSTGRES_PASSWORD` from `.env`, volume `pgdata`, `pg_isready` health check, `mem_limit: 1g`, no
      published port); `app` (`ghcr.io/nguyenphamkhoi/edgefromzero-platform:${IMAGE_TAG}`, `mem_limit: 1536m`,
      `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=70`, waits for a healthy `postgres`, volumes `uploads:/data/uploads`,
      `keys:/keys:ro`, no published port, management port 8081 neither published nor proxied); `caddy`
      (`caddy:2.x-alpine` pinned, the only published ports `80` and `443`, `mem_limit: 256m`, volumes `web`, `uploads`
      read-only, `caddy-data`, `./Caddyfile`, `${CERTS_DIR:-./certs}` read-only); named volumes `pgdata`, `uploads`,
      `keys`, `web`, `caddy-data` (ADR 0016) (derived)
- [ ] The app's environment is listed variable by variable (never `env_file: .env`, so the backup passphrase and R2 keys
      never reach the app): `SPRING_DATASOURCE_URL=jdbc:postgresql://postgres:5432/platform?currentSchema=public`,
      `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SERVER_PORT=8080`, `MANAGEMENT_SERVER_PORT=8081`,
      `APP_PUBLIC_URL`, `SITE_BETA`, `FILE_STORAGE_ROOT=/data/uploads`, `JWT_SIGNING_KEYS_DIR=/keys`, `JWT_ACTIVE_KID`,
      `TOTP_ENCRYPTION_KEY`, `TRUSTED_PROXY_HEADER`, the `MAIL_*` variables, `MAIL_DAILY_LIMIT`,
      `BOOTSTRAP_ADMIN_EMAIL`, the `OAUTH_*` variables; OPS-08's `.env.example` lists each (derived)
- [ ] `deploy/prod/Caddyfile`: site `{$DOMAIN}` with `tls /certs/origin.pem /certs/origin.key`; `encode zstd gzip`;
      `/api/*`, `/rss.xml`, `/sitemap.xml`, `/robots.txt`, `/.well-known/jwks.json` → `reverse_proxy app:8080` (the last
      three answer `404` until Phase 2 builds them); request bodies on `/api/*` ≤ 12 MB; `handle_path /media/*` → `root
      /srv/uploads/public`, `file_server` without browse, `Cache-Control: public, max-age=31536000, immutable` (plan
      decision 33: Caddy serves `/media` in production); everything else: `root /srv/web`, `try_files {path}
      /index.html`, `file_server`, `/assets/*` immutable for a year, `index.html` `no-cache` (derived)
- [ ] Security headers on every answer (ARCHITECTURE §7.3): `Strict-Transport-Security max-age=31536000`,
      `X-Content-Type-Options nosniff`, `Referrer-Policy strict-origin-when-cross-origin`, a `Content-Security-Policy`
      with `default-src 'self'`, `img-src 'self' https://i.ytimg.com data: blob:`, `frame-src
      https://www.youtube-nocookie.com`, `style-src 'self' 'unsafe-inline'` (Ant Design's runtime styles), `script-src
      'self'`, `frame-ancestors 'none'`, `base-uri 'self'`, `form-action 'self'`; `-Server`; `X-Robots-Tag "noindex,
      nofollow"` when `{env.SITE_BETA}` is `true` (an expression matcher) (derived)
- [ ] Production compose locally (work machine): an image built as `…:local`, a self-signed pair for `localhost` made
      with `openssl req -x509` into the ignored `deploy/prod/certs/`, an ignored `deploy/prod/.env` with
      `DOMAIN=localhost`, `IMAGE_TAG=local`, `SITE_BETA=true`; `generate-signing-key local-1` run once; then
      `https://localhost` serves the SPA, `/api/v1/public/auth/providers` answers, `X-Robots-Tag` present; `docker stats
      --no-stream` after the first page load recorded in the Result (plan §6 step 15). The steps go into
      LOCAL_DEVELOPMENT.md, section "Production stack locally" (derived)
- [ ] `deploy/compose.yml` profile `app`: `app` built from the repository root with `backend/Dockerfile`, pointed at the
      compose `postgres` and `mailpit` services, `APP_PUBLIC_URL=https://localhost:8443`, a fixed local-only
      `TOTP_ENCRYPTION_KEY` written in the file (like the local database password, not a secret); one-shot `keys-init`
      (`generate-signing-key local-1 --if-missing`) and `web-init` (`copy-web /srv/web`) services; `caddy` with
      `deploy/prod/Caddyfile`, `DOMAIN=localhost`, the self-signed pair, host port `8443` (outside EduMng's ports, plan
      decision 32) (derived)
- [ ] `.gitignore`: `deploy/prod/.env`, `deploy/prod/certs/` (derived)
- [ ] Checks (plan §10). On this Mac: `sh -n backend/docker/entrypoint.sh`, the YAML parse of both compose files with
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
