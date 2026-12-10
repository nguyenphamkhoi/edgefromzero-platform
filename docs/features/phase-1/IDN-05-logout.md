# IDN-05 — Logout

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Done |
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

- [x] Ends the current session (family) and clears the cookie; "log out everywhere" ends every session
- [x] Logout: the cookie's token → its session `revoked_at = now`; clearing = the same cookie name, path and attributes with
      `Max-Age=0` (derived)
- [x] Log out everywhere: every non-revoked session of `sub` revoked in one statement; the response clears this browser's
      cookie (a cookie with `Path=/api/v1/auth` may be set from any path) (derived)
- [x] The access tokens already issued stay valid until they expire (≤ 15 min, ADR 0005); the SPA drops its token at once
      (derived)
- [x] Audit: log out everywhere writes `identity.audit.recorded` action `session.all-revoked` (actor = the member)
      (derived)
- [x] Endpoint tests: logout success (session revoked, cookie cleared, a later refresh with that cookie →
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

- Backend: `EndSession` (`logout(rawCookie)`: lock the token row, `RefreshTokenStore.revokeSession`, idempotent, a used or
  already revoked token still answers `204`; `logoutEverywhere(userId, ip)`: new `RefreshTokenStore.revokeAllSessions`, one
  `UPDATE ... WHERE user_id = ? AND revoked_at IS NULL`, then `AuditRecorder` action `session.all-revoked`, actor = the
  member's handle, `after {revokedSessions}`). `LogoutController` (`POST /api/v1/auth/logout`, public, always `204`, cookie
  cleared) and `MySessionsController` (`DELETE /api/v1/me/sessions`, `204`, cookie cleared; IDN-14 adds `GET` and
  `DELETE /{id}` to it). No migration; no new event type (ARCHITECTURE 6.4 row of `audit.recorded` already covers it).
- Tests: `EndSessionTest` 4, `LogoutControllerTest` 5 (web slice, real security chain), `LogoutIT` 4 (written, skipped
  without Docker: revoke + later refresh `401`, no cookie / unknown / twice `204`, two sessions revoked + other member
  untouched + audit row, `401`). Frontend: `logout.test.ts`, `SecurityPage.test.tsx` (cancel, confirm, error).
- Frontend: `logout()` drops the token, clears the shared `queryClient` (`shared/api/queryClient.ts`) and posts the logout;
  the user menu navigates to `/`. `/account/security` (`SecurityPage`, modal confirmation, `useLogoutEverywhere`) is a
  stub section IDN-07 and IDN-14 extend.
- Deviations: (1) The "Log out" menu exists only in `PublicLayout`'s header; `AccountLayout` and `AdminLayout` have no user
  menu yet, so there is no second place to add it (add it when a layout gets a header). (2) `after` of the audit entry
  holds the count of revoked sessions (the spec names no payload).
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
