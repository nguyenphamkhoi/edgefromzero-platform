# IDN-04 — Refresh rotation

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Done |
| Depends on | IDN-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-04 |

## 1. Goal

The SPA exchanges its refresh cookie for a new access token; each refresh token works once, two tabs racing are tolerated,
and a stolen token replayed later ends the whole session.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/refresh` | public (cookie `efz_refresh`) | — | `200 {accessToken, expiresIn}` + rotated cookie | `401 REFRESH_TOKEN_INVALID` (missing, unknown, expired, race; no `Set-Cookie`), `401 TOKEN_REUSED` (cookie cleared) |

## 3. Rules and acceptance criteria

- [ ] ADR 0006: single use under a row lock; reuse within 10 s → `401 REFRESH_TOKEN_INVALID` without revocation; later
      reuse → family revoked, `401 TOKEN_REUSED`, audited; 20 parallel refreshes with one token → exactly one success (test)
- [ ] One transaction: `SELECT … FROM identity.refresh_tokens WHERE token_hash = ? FOR UPDATE`; live (unused, unexpired,
      session not revoked) → `used_at = now`, `replaced_by_hash` = the new hash, a new row (`expires_at` now + 30 days,
      sliding), `sessions.last_used_at` and `ip` updated (derived)
- [ ] The new access token is built from the account's current roles, verification and the session's `mfa_passed`, so role
      changes and bans take effect here (derived, IDN-10)
- [ ] Refused with `401 REFRESH_TOKEN_INVALID` (and nothing revoked): the account is `DELETED`, or banned (the ban part
      by IDN-16); a session with `revoked_at` set (derived)
- [ ] Reuse later than 10 s (`platform.identity.refresh-race-window`): `sessions.revoked_at` set, all its tokens unusable,
      the cookie cleared, `identity.audit.recorded` action `session.token-reused` (actor `system`, target `user`/<id>,
      `after {sessionId}`) (derived)
- [ ] Job `identity.token-cleanup` hourly: deletes refresh tokens expired more than a day ago, one-time tokens past
      `expires_at` + 1 day, attempt counters whose window ended, sessions revoked or unused for 30 days (derived,
      ARCHITECTURE §11)
- [ ] Tests: success (rotated cookie, old token now used), expired, unknown, race within 10 s (`REFRESH_TOKEN_INVALID`,
      session alive), reuse after 10 s (`TOKEN_REUSED`, session revoked, audit row in the outbox), revoked session; the
      20-thread test (exactly one `200`, nineteen `401 REFRESH_TOKEN_INVALID`); the clean-up job with the clock

## 4. Data and events

No migration. Event `identity.audit.recorded` (`session.token-reused`).

## 5. Security

Only hashes are stored. The race window answers without `Set-Cookie`, so the winning tab's cookie stays. CSRF: the cookie
is `SameSite=Lax` and the endpoint is POST-only with a JSON response that a cross-site page cannot read.

## 6. Frontend

The shell's client (OPS-03) already shares one refresh between concurrent `401`s; adjust it to the real response, keep the
silent refresh at start, and on `TOKEN_REUSED` clear the store and show "Your session ended; log in again".

## 7. Result

Status: `Done (unverified: Testcontainers)`. All criteria are built and unit-tested; the ITs could not run (no Docker).

- Backend (identity `session`): `POST /api/v1/auth/refresh` (`200 {accessToken, expiresIn}` + rotated cookie; `401
  REFRESH_TOKEN_INVALID` without `Set-Cookie`; `401 TOKEN_REUSED` with the cookie cleared). `RefreshSession` runs in one
  transaction under `SELECT ... FOR UPDATE OF` the token row and returns a sealed result (`Rotated`, `Invalid`, `Reused`)
  so the revocation and the audit outbox row commit. Setting `platform.identity.refresh-race-window` (`PT10S`). Audit
  `session.token-reused` through `AuditRecorder`. `RefreshCookie.clear`. Job `identity.token-cleanup` (`TokenCleanup`,
  `TokenCleanupJob`, cron `platform.identity.token-cleanup-cron`, off in tests), batches of 1000. No migration.
- Frontend: the shell client already shared one refresh and restored the session at start; added `sessionEnded` to the
  auth store (set when a refresh answers `TOKEN_REUSED`), the message "Your session ended; log in again." on the login page,
  `restoreSession.test.ts`.
- Commands: `./mvnw clean verify -Dmodule=identity` green (239 unit and boundary tests; 50 ITs skipped, 7 new in
  `RefreshIT` incl. the 20-thread case and the clean-up); new unit tests `RefreshSessionTest` 8, `TokenCleanupTest` 3,
  `RefreshControllerTest` 4; spotless green; `gen-api` run. Frontend `format:check`, `lint`, `typecheck`, `test` (73),
  `build` green.
- Deviations: (1) Sessions are deleted when revoked more than a day ago (not at once), so a replay right after a revocation
  still answers `TOKEN_REUSED`; spec said "revoked or unused for 30 days". (2) Attempt counters are cleaned when their window
  started over a day ago (the table keeps no window length; all windows are at most an hour). (3) The banned-account refusal
  waits for IDN-16.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
