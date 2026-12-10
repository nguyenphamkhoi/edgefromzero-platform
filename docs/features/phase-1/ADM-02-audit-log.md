# ADM-02 — Audit log

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | admin (+ frontend) |
| Status | Done |
| Depends on | OPS-02, OPS-03, IDN-10 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, ADM-02 |

## 1. Goal

Every sensitive action of any module lands in one audit log that an Administrator can filter, kept two years.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/audit-log` | `AUDIT_READ` (`mfa: true`) | query `actorId?`, `action?`, `targetType?`, `targetId?`, `from?`, `to?` (ISO instants), `page` (0…), `size` (≤ 100, default 50) | `200 {items: [{id, occurredAt, actorId, actorLabel, action, targetType, targetId, ip, before, after, module}], page, size, total}` newest first | `400 VALIDATION_FAILED` (`from` after `to`, size > 100), `403 FORBIDDEN`, `403 MFA_REQUIRED` |

## 3. Rules and acceptance criteria

- [x] `admin.audit_log` fed by `*.audit.recorded` (actor, action, target type and id, IP, before/after JSON without secrets,
      time); `GET /api/v1/admin/audit-log` filtered by actor, action, target, date; kept 2 years, then deleted by a job
- [x] Subscriber `admin.audit-log` on `*.audit.recorded`: inbox check (OPS-02), then one insert; `event_id` unique, so a
      second delivery is a no-op even past the inbox's 30 days (derived)
- [x] `module` = the event type's first segment; an envelope missing `action` or `targetType` → `IllegalArgumentException`
      (dead letter at once) (derived, ADR 0004)
- [x] `before`/`after` are stored as given; a defensive filter drops keys named `password`, `passwordHash`, `token`,
      `secret`, `code`, `recoveryCodes` at any depth (derived)
- [x] Job `admin.audit-retention` daily: deletes rows with `occurred_at` older than 2 years (`platform.admin.audit-retention`
      = `P730D`); added to ARCHITECTURE §11 (derived, gap 9)
- [x] `GET /api/v1/admin/audit-log` itself is not audited (derived)
- [x] Tests: subscriber (insert, duplicate delivery, secret keys dropped, contract error → dead letter); endpoint success
      with each filter, validation, forbidden (MODERATOR; ADMIN without mfa), pagination bound; retention job with the
      clock

## 4. Data and events

Migration `V202612070210__admin_audit_log.sql` (DATABASE §9): `audit_log` (`id UUID` pk, `event_id UUID`
`audit_log_event_uq`, `occurred_at`, `actor_id UUID` null, `actor_label VARCHAR(64)`, `action VARCHAR(80)`,
`target_type VARCHAR(40)`, `target_id VARCHAR(64)`, `ip VARCHAR(45)` null, `before JSONB`, `after JSONB`,
`module VARCHAR(20)`); indexes `audit_log_occurred_idx` (`occurred_at DESC`), `audit_log_actor_idx`,
`audit_log_target_idx` (`target_type`, `target_id`), `audit_log_action_idx`. Subscribes to `*.audit.recorded`. DATABASE §9
marked built for `audit_log`.

## 5. Security

Readable only with `AUDIT_READ` and `mfa: true`. The IP is kept 2 years (DATABASE §2.5). No journal content ever reaches
the audit log (ADR 0024).

## 6. Frontend

`admin` chunk: `/admin/audit-log` (`AuditLogPage`) in the Admin layout behind `<Can perm="AUDIT_READ">`: an Ant Design table
(time in the viewer's zone, actor, action, target, IP), filters (actor id, action, target type and id, date range),
server-side pagination, a row expander showing `before`/`after` as formatted JSON text (plain text, no HTML). Admin menu
item "Audit log".

## 7. Result


Built in two slices (backend, then frontend). Backend: `admin/auditlog/{api,application,domain,infrastructure}`, migration
`V202612070210__admin_audit_log.sql`, subscriber `admin.audit-log` on `*.audit.recorded`, `GET /api/v1/admin/audit-log`
(`@PreAuthorize AUDIT_READ`; MFA by the security chain), job `admin.audit-retention` (daily 04:15 UTC, batches of 1000).
Frontend: `features/admin/auditlog` (`api.ts`, `types.ts` aliasing the generated types, `AuditLogPage`), route
`/admin/audit-log`, menu item "Audit log" shown with `AUDIT_READ`.

Checks: `./mvnw clean verify -Dmodule=admin` green (unit and web-slice tests: 21; `AuditLogIT` 4 tests skipped, no Docker);
`spotless:check` green; `scripts/gen-api.sh` ran; frontend `format:check`, `lint`, `typecheck`, `test` (50), `build` with the
bundle check green. Not run: the Testcontainers test `AuditLogIT` (subscriber insert, duplicate delivery past the inbox,
contract error, retention against PostgreSQL), so the status stays unverified.

Deviations:

- A payload without `targetId` is also a contract error (the column is `NOT NULL`); a missing `actorLabel` becomes `system`.
- Query-parameter validation (`page` < 0, `size` outside 1 to 100, `from` after `to`) is in `AuditLogQuery`, answered as
  `VALIDATION_FAILED`; `before` and `after` are returned as JSON objects.
- The response item is named `AuditLogItem` (a nested `Item` gave a generic name in the OpenAPI document).
- The page lives in `features/admin/auditlog/`, inside the `admin` chunk that `vite.config.ts` and the bundle check name by path.
- The test setup gained a `ResizeObserver` stub (Ant Design's table needs it in jsdom).
- Settings `platform.admin.audit-retention` and `platform.admin.audit-retention-cron` (env `PLATFORM_ADMIN_AUDIT_RETENTION*`)
  are documented in `docs/LOCAL_DEVELOPMENT.md`; none is a secret, so `.env.example` is unchanged.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
