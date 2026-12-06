# IDN-04 — Refresh rotation

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Planned |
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

