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

The frontend and `scripts/gen-api.sh` arrive with later Phase 1 features.

## Ports

| Service | Host port | Container port | Notes |
|---|---|---|---|
| PostgreSQL | 5442 | 5432 | database `platform` |
| Mailpit SMTP | 1035 | 1025 | the app sends here |
| Mailpit UI | 8035 | 8025 | http://localhost:8035 |
| App | 8180 | | API, `/livez`, `/readyz` |
| Management | 8181 | | actuator, management port only |
| Vite dev server | 5183 | | proxies `/api` and `/media` to 8180 |

The ports avoid EduMng's (5432/5433, 1025/1026, 8025/8026, 8080-8090, 5173), so both projects run side by side.

## Variables

Every value of `application-local.yml` can be overridden by an environment variable. Later features add their rows here.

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
| `PLATFORM_NOTIFICATION_DELIVERY_CLEANUP_CRON` | `0 45 3 * * *` | Daily clean-up of sent deliveries older than 90 days; `-` switches it off |
| `APP_PUBLIC_URL` | `http://localhost:5183` | Public base URL used in links and emails |
| `FILE_STORAGE_ROOT` | `./.local/uploads` | Root of uploaded files (`platform.storage.root`), relative to `backend/`; `public/` is served at `/media`, `private/` never (ignored by git) |
| `TRUSTED_PROXY_HEADER` | empty | Header that carries the client IP behind a proxy (`CF-Connecting-IP` in production); empty uses the socket address. Never set it where clients reach the app directly |
| `PLATFORM_RATELIMIT_PER_SECOND` | `20` | Refill rate of each rate-limit bucket (per client IP and per account), requests per second |
| `PLATFORM_RATELIMIT_BURST` | `40` | Size of each rate-limit bucket (largest burst) |
| `JWT_SIGNING_KEYS_DIR` | `./.local/keys` | Folder of the signing keys, relative to `backend/` (ignored by git) |
| `JWT_ACTIVE_KID` | `dev-1` | Kid of the active signing key; a new kid rotates the previous key to retiring |
| `PLATFORM_EVENTS_RELAY_INTERVAL` | `1000` | Milliseconds between two outbox relay rounds; `0` switches them off |
| `PLATFORM_EVENTS_CLEANUP_CRON` | `0 30 3 * * *` | Daily event clean-up; `-` switches it off |

`backend/.local/` is ignored by git. The development signing key `dev-1` is generated on first start into
`backend/.local/keys/` (local profile only; any other profile stops the start when the file is missing). Planned for later
features: the first Administrator comes from `BOOTSTRAP_ADMIN_EMAIL` with an invitation email
(IDN-06); the compose profile `app` with the app image and Caddy (OPS-07).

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
