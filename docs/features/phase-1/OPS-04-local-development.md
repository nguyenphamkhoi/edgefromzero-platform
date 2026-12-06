# OPS-04 — Local development

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | deploy, platform (configuration), docs |
| Status | Planned |
| Depends on | OPS-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-04 |

## 1. Goal

A developer starts PostgreSQL and Mailpit with one command, runs the app and the SPA, and finds every command, port and
variable in `docs/LOCAL_DEVELOPMENT.md`.

## 2. API

—

## 3. Rules and acceptance criteria

- [ ] `deploy/compose.yml` runs PostgreSQL 16 and Mailpit (ports chosen not to clash with EduMng); profile `app` adds the
      app image and Caddy; a development signing key is generated on first start into an ignored folder; the first
      Administrator comes from `BOOTSTRAP_ADMIN_EMAIL` (invitation email to set the password); `docs/LOCAL_DEVELOPMENT.md`
      lists every command, port and variable
- [ ] Parts carried by later features (plan decisions 12–14): the `app` profile → OPS-07; the development signing key →
      IDN-17 (into `backend/.local/keys/`); the bootstrap Administrator → IDN-06. This feature is `Done` without them; each
      of those specs lists the criterion, and the close checks all three (§6 of the plan) (derived)
- [ ] Ports (plan decision 32): PostgreSQL host `5442` → 5432, Mailpit SMTP `1035` → 1025 and UI `8035` → 8025, app
      `8180`, management `8181`, Vite `5183`; compose project name `efz-platform`; health checks so `up -d --wait` returns
      when both are ready (derived)
- [ ] Database `platform`, user `platform`, password `platform` (local only, written in compose, not a secret); a volume
      `efz-pgdata` (derived)
- [ ] `application-local.yml` (profile `local`, the default of `spring-boot:run` via the Maven plugin's profiles) points to
      those ports, `APP_PUBLIC_URL=http://localhost:5183`, `MAIL_DAILY_LIMIT=1000`, `FILE_STORAGE_ROOT=backend/.local/uploads`,
      `JWT_SIGNING_KEYS_DIR=backend/.local/keys`; every value overridable by an environment variable (derived)
- [ ] `backend/.local/` ignored in `.gitignore` (derived)
- [ ] `docs/LOCAL_DEVELOPMENT.md`: prerequisites (JDK 21, Node 22 with corepack, or Node 25+ with `npx --yes pnpm@9`,
      Docker); start/stop/reset; the commands of CODING_RULES → Commands with their `npx` equivalents; ports table;
      variables table (name, default locally, meaning; later features add their rows); Mailpit; troubleshooting (port taken,
      a stale volume, no Docker → integration tests skipped unless `-Dit.requireDocker=true`) (derived)
- [ ] `docs/README.md` links LOCAL_DEVELOPMENT.md (derived)

## 4. Data and events

—

## 5. Security

The local password and the Mailpit setup are not secrets and never reused outside `compose.yml`. No real address
receives mail locally: Mailpit catches all.

## 6. Frontend

—

## 7. Result

