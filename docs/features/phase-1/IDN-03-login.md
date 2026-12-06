# IDN-03 — Login

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Planned |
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

- [ ] `POST /api/v1/auth/login` returns the access token and sets the refresh cookie; wrong credentials
      `401 INVALID_CREDENTIALS` for unknown email too, with a dummy BCrypt check; 5 failures / 15 min per account and per
      IP → `429`; banned account → the same `401` plus nothing revealed; staff with TOTP → `mfaRequired` + ticket
- [ ] Counters (ADR 0006) `login:acct:<sha256(lower(email))>` and `login:ip:<ip>`, both incremented **before** the check;
      the sixth attempt in the window → `429` with `Retry-After` = seconds to the window's end; a success deletes the
      account key and takes one off the IP key, so only failures remain (derived)
- [ ] Refused alike with `401 INVALID_CREDENTIALS` and one BCrypt check: unknown email, wrong password, no credential
      (OAuth-only), status `DELETED`, an active ban (the ban check is added and tested by IDN-16) (derived)
- [ ] An unverified (`PENDING_VERIFICATION`) account logs in; its token lacks `FORUM_PARTICIPATE` and `JOURNAL_USE`
      (IDN-02 criterion, tested here) (derived)
- [ ] Success: a `sessions` row (user agent ≤ 255 characters, IP from OPS-05, `last_used_at`, `mfa_passed`), a refresh
      token (256 random bits, SHA-256 hash in `refresh_tokens`, `expires_at` now + 30 days), `users.last_login_at`; the
      access token carries `sid` = session id, `roles`, `perms` (IDN-10), `mfa` = `mfa_passed` (derived)
- [ ] Cookie `efz_refresh`: `HttpOnly; Secure; SameSite=Lax; Path=/api/v1/auth; Max-Age=2592000` (derived, ARCHITECTURE
      §7.1)
- [ ] An account with confirmed TOTP (any role, ADR 0008; gap 13) gets `mfaRequired` + a ticket instead: the branch and
      its test are added by IDN-09, which owns the TOTP tables (derived)
- [ ] A shared `SessionStarter` (start a session, issue the pair, write the cookie) is reused by IDN-04, IDN-06, IDN-08,
      IDN-09 (derived)
- [ ] Endpoint tests: success (token claims, cookie attributes, session row), validation, unknown email and wrong password
      (same body, BCrypt called — a spy on the `PasswordEncoder` boundary), the sixth failure per account and per IP
      (`429`), a success resets the account counter; a multi-thread test: 20 parallel wrong logins → at most 5 reach the
      password check

## 4. Data and events

Migration `V202612070220__identity_sessions.sql` (DATABASE §4): `sessions` (S): `user_id` fk, `user_agent VARCHAR(255)`,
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

