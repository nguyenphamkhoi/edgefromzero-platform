# IDN-03 — Login

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Done |
| Depends on | IDN-01, IDN-10, IDN-17 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-03 |

## 1. Goal

A member logs in with email and password, gets a 15-minute access token and a 30-day refresh cookie; guessing is limited
and no answer reveals whether an account exists or is banned.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/login` | public | `{email, password}` | `200 {accessToken, expiresIn, mfaRequired: false}` + `Set-Cookie: efz_refresh=…`; or `200 {mfaRequired: true, mfaTicket}` (no cookie) | `400 VALIDATION_FAILED`, `401 INVALID_CREDENTIALS`, `429 RATE_LIMITED` (+ `Retry-After`) |

## 3. Rules and acceptance criteria

- [x] `POST /api/v1/auth/login` returns the access token and sets the refresh cookie; wrong credentials
      `401 INVALID_CREDENTIALS` for unknown email too, with a dummy BCrypt check; 5 failures / 15 min per account and per
      IP → `429`; banned account → the same `401` plus nothing revealed; staff with TOTP → `mfaRequired` + ticket
- [x] Counters (ADR 0006) `login:acct:<sha256(lower(email))>` and `login:ip:<ip>`, both incremented **before** the check;
      the sixth attempt in the window → `429` with `Retry-After` = seconds to the window's end; a success deletes the
      account key and takes one off the IP key, so only failures remain (derived)
- [x] Refused alike with `401 INVALID_CREDENTIALS` and one BCrypt check: unknown email, wrong password, no credential
      (OAuth-only), status `DELETED`, an active ban (the ban check is added and tested by IDN-16) (derived)
- [x] An unverified (`PENDING_VERIFICATION`) account logs in; its token lacks `FORUM_PARTICIPATE` and `JOURNAL_USE`
      (IDN-02 criterion, tested here) (derived)
- [x] Success: a `sessions` row (user agent ≤ 255 characters, IP from OPS-05, `last_used_at`, `mfa_passed`), a refresh
      token (256 random bits, SHA-256 hash in `refresh_tokens`, `expires_at` now + 30 days), `users.last_login_at`; the
      access token carries `sid` = session id, `roles`, `perms` (IDN-10), `mfa` = `mfa_passed` (derived)
- [x] Cookie `efz_refresh`: `HttpOnly; Secure; SameSite=Lax; Path=/api/v1/auth; Max-Age=2592000` (derived, ARCHITECTURE
      §7.1)
- [x] An account with confirmed TOTP (any role, ADR 0008; gap 13) gets `mfaRequired` + a ticket instead: the branch and
      its test are added by IDN-09, which owns the TOTP tables (derived)
- [x] A shared `SessionStarter` (start a session, issue the pair, write the cookie) is reused by IDN-04, IDN-06, IDN-08,
      IDN-09 (derived)
- [x] Endpoint tests: success (token claims, cookie attributes, session row), validation, unknown email and wrong password
      (same body, BCrypt called — a spy on the `PasswordEncoder` boundary), the sixth failure per account and per IP
      (`429`), a success resets the account counter; a multi-thread test: 20 parallel wrong logins → at most 5 reach the
      password check

## 4. Data and events

Migration `V202612071610__identity_sessions.sql` (renumbered from V202612070220 to avoid a collision) (DATABASE §4): `sessions` (S): `user_id` fk, `user_agent VARCHAR(255)`,
`ip VARCHAR(45)`, `last_used_at`, `revoked_at`, `mfa_passed BOOLEAN`; `sessions_user_idx`. `refresh_tokens`:
`token_hash CHAR(64)` pk, `session_id` fk, `issued_at`, `expires_at`, `used_at`, `replaced_by_hash`;
`refresh_tokens_session_idx`. No events (logins are not audited).

## 5. Security

Anonymous endpoint, one answer for every refusal, constant work (BCrypt cost 12). Limits counted before the check. No
email, IP or token in logs. The access token is never set as a cookie.

## 6. Frontend

`auth` chunk: `/login` (`LoginPage`, react-hook-form + zod, `noValidate`); on success `setSession` in the auth store and
navigate to `next` or `/`; `INVALID_CREDENTIALS` and `RATE_LIMITED` shown above the form; links to register, forgot
password, resend verification. Public header: account menu with the handle when logged in.

## 7. Result

Status: `Done`. All criteria are built and tested; the ITs ran on the work machine (Docker) on 2026-12-10 and in CI.

- Backend (identity `login`, `session`): `POST /auth/login` (`200` token + cookie, or `mfaRequired` + ticket; `400`, `401
  INVALID_CREDENTIALS`, `429` + `Retry-After`). Migration `V202612071610__identity_sessions.sql`: `sessions` (+ `created_at`)
  and `refresh_tokens`. `SessionStarter` (also sets `users.last_login_at`) and `RefreshCookie.write` are reused by IDN-04.
  Ports `PasswordVerifier`, `AttemptCounterReset` (clear/release), `MfaRequirement` (default bean always false; IDN-09
  replaces it; `MfaTickets` issues 5-minute `MFA_TICKET` one-time tokens). Counters `login:acct:<sha256(email)>` and
  `login:ip:<ip>`, 5 per 15 min, counted before the check; success clears the account key and releases one IP attempt; one
  BCrypt check always (dummy hash when nothing to compare); `Cache-Control: no-store`.
- Frontend (`auth` chunk): `/login` (`LoginPage`, react-hook-form + zod, `noValidate`, `loginSchema`), `useLogin` in `api.ts`
  (token to the in-memory store only), `safeNext` (same-site `next` only, else `/`), `INVALID_CREDENTIALS` message and a
  `RATE_LIMITED` message naming the `Retry-After` wait in `shared/api/errorMessages.ts`; `ApiError.retryAfter` read in
  `client.ts`. Error alert is focused; links to register and `/verify-email/resend` (IDN-02 hand-over); a `mfaRequired`
  answer shows a placeholder message and stores nothing. The header account menu already existed (OPS-03). Tests:
  `LoginPage.test.tsx` (11) and a stub-mode Playwright case in `e2e/smoke.spec.ts`.
- Commands: `./mvnw clean verify -Dmodule=identity` green (224 unit + boundary tests; 43 ITs skipped, 9 new `LoginIT`, 2 new
  `AttemptCountersIT`); `LoginTest` 15 (incl. 20 parallel wrong logins: at most 5 reach the password check; an unverified
  account's token lacks `FORUM_PARTICIPATE` and `JOURNAL_USE`), `LoginControllerTest` 6, `RefreshTokenSecretTest` 4; spotless
  green; `gen-api` run. Frontend `format:check`, `lint`, `typecheck`, `test` (62 passed), `build` (bundle check ok) green.
- Not run here: the ITs (no Docker); the Playwright case (no browser for macOS 13).
- Deviations: (1) `handle` and `displayName` claims added to the access token (not in ADR 0005; the OPS-03 store reads
  them). (2) The MFA branch goes through the `MfaRequirement` port stub until IDN-09. (3) No ban check (IDN-16). (4) A
  `DELETION_SCHEDULED` account can log in (IDN-13 cancels). (5) `sessions.created_at` added. (6) The cookie is always
  `Secure`. (7) No "forgot password" link: the route comes with IDN-05.
- Follow-ups: re-verify with Docker: `(cd backend && ./mvnw clean verify -Dmodule=identity -Dit.requireDocker=true)`; IDN-04
  reuses `SessionStore`, `RefreshTokenSecret`, `RefreshCookie` and builds the session clean-up (30 days) with its token
  clean-up job; IDN-05 adds the forgot-password link.
- Commit: not committed (the orchestrator commits).
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
