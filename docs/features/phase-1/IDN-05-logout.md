# IDN-05 — Logout

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Planned |
| Depends on | IDN-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-05 |

## 1. Goal

A member ends the session of this browser, or every session of the account at once.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/logout` | public (cookie `efz_refresh`) | — | `204`, cookie cleared | — (a missing or unknown cookie still answers `204`) |
| DELETE | `/api/v1/me/sessions` | authenticated | — | `204`, cookie cleared | `401 UNAUTHENTICATED` |

## 3. Rules and acceptance criteria

- [ ] Ends the current session (family) and clears the cookie; "log out everywhere" ends every session
- [ ] Logout: the cookie's token → its session `revoked_at = now`; clearing = the same cookie name, path and attributes with
      `Max-Age=0` (derived)
- [ ] Log out everywhere: every non-revoked session of `sub` revoked in one statement; the response clears this browser's
      cookie (a cookie with `Path=/api/v1/auth` may be set from any path) (derived)
- [ ] The access tokens already issued stay valid until they expire (≤ 15 min, ADR 0005); the SPA drops its token at once
      (derived)
- [ ] Audit: log out everywhere writes `identity.audit.recorded` action `session.all-revoked` (actor = the member)
      (derived)
- [ ] Endpoint tests: logout success (session revoked, cookie cleared, a later refresh with that cookie →
      `401 REFRESH_TOKEN_INVALID`), logout without cookie (`204`), logout everywhere with two sessions (both revoked), the
      other member's sessions untouched, unauthenticated (`401`)

## 4. Data and events

No migration. Event `identity.audit.recorded` (`session.all-revoked`).

## 5. Security

Logout needs no bearer token (an expired SPA can still end its session); it can only revoke the session whose secret
cookie it holds.

## 6. Frontend

"Log out" in the account menu (all layouts): calls logout, clears the store, goes to `/`. "Log out everywhere" button in
`/account/security` (IDN-07's page, or a stub section created here) with a confirmation dialog.

## 7. Result

