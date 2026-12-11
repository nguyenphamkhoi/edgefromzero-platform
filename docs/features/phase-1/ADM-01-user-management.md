# ADM-01 — User management

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (feature `useradmin`, plan decision 19) + frontend (admin chunk) |
| Status | Done |
| Depends on | IDN-02, IDN-08, IDN-09, IDN-14, IDN-16, ADM-02 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, ADM-01 |

## 1. Goal

An Administrator finds any account, sees its roles, sessions, linked logins, TOTP state and sanctions, and acts on it, each
action audited.

## 2. API

All under `/api/v1/admin/users`, `mfa: true` required.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/users` | `USER_MANAGE` | query `q?` (email, handle or display name, ≥ 2 chars), `role?`, `status?`, `sanction?` (`BANNED`/`MUTED`), `page`, `size` (≤ 100, default 25) | `200 {items: [{id, email, handle, displayName, roles, status, banned, muted, createdAt, lastLoginAt}], page, size, total}` | `400 VALIDATION_FAILED`, `403` |
| GET | `/api/v1/admin/users/{id}` | `USER_MANAGE` | — | `200 {…list fields, emailVerifiedAt, sessions: [{id, device, ip, lastUsedAt}], oauthLinks: [{provider, linkedAt}], totpEnabled, sanctions: [active and past]}` | `403`, `404` |
| POST | `/api/v1/admin/users/{id}/verification-email` | `USER_MANAGE` | — | `202` | `403`, `404`, `409 ALREADY_VERIFIED` |
| DELETE | `/api/v1/admin/users/{id}/totp` | `USER_MANAGE` | — | `204` | `403`, `404`, `409 TOTP_NOT_ENABLED` |
| DELETE | `/api/v1/admin/users/{id}/sessions` | `USER_MANAGE` | — | `204` | `403`, `404` |
| PUT | `…/{id}/roles` (IDN-10), POST/DELETE `…/{id}/ban`, `…/{id}/mute` (IDN-16) | as there | | | |

## 3. Rules and acceptance criteria

- [x] `/admin/users`: search by email, handle, name, role, status; detail with roles, sessions, OAuth links, TOTP state,
      sanctions; actions: change roles, resend verification, ban/unban, mute, reset TOTP, revoke sessions; every action
      audited; requires ADMIN with `mfa`
- [x] Search: `q` matches `email` and `handle` by prefix (lower-cased) and `display_name` by `ILIKE` contains; filters
      combine with AND; `DELETED` accounts only with `status=DELETED`; one query with a count, no N+1 (roles and active
      sanctions fetched in one batched query per page) (derived)
- [x] Resend verification: as IDN-02's resend for that account, without the member's hourly limit; audit
      `user.verification-resent` (derived)
- [x] Reset TOTP: deletes the factor and recovery codes, revokes the account's sessions (a staff account must set it up
      again at the next login); audit `user.totp-reset` (derived, ADR 0008 consequences)
- [x] Revoke sessions: every live session revoked; audit `session.all-revoked` (actor = the Administrator) (derived)
- [x] The detail view is read-only data of identity; journal data never appears (ADR 0024) (derived)
- [x] Tests: search by each filter and `q`, paging bound, detail, each action's success, forbidden (MODERATOR; ADMIN with
      `mfa: false`), not found, conflict (`ALREADY_VERIFIED`, `TOTP_NOT_ENABLED`)

## 4. Data and events

No migration: the prefix searches use `users_email_live_uq` and `users_handle_live_uq`; the display-name `ILIKE` scans,
which is fine at this size. Events: `identity.user.verification-requested`,
`identity.audit.recorded`.

## 5. Security

`USER_MANAGE` + `mfa: true` on every application method; IP and email visible to Administrators only (personal data, not
logged).

## 6. Frontend

`admin` chunk, Admin layout, menu item "Users" behind `<Can perm="USER_MANAGE">`. C1: `/admin/users` (`UsersPage`: search
box, role/status/sanction filters, server-paged table) and `/admin/users/:id` (`UserDetailPage`: header with handle and
status tags; tabs Roles, Sessions, Logins and TOTP, Sanctions). C2: actions as dialogs with confirmation: roles
(checkboxes, `LAST_ADMINISTRATOR` message), ban (reason, until date or "forever"), unban, mute (reason, until), unmute,
resend verification, reset TOTP, revoke sessions; each invalidates the detail and list queries.

## 7. Result

Built on branch `feat/ADM-01-user-management` (slices A, C1, C2).

- Backend, feature `identity/useradmin`: `UserAdminController` (`searchUsers`, `userDetail`, `resendVerificationEmail`,
  `resetTotp`, `revokeUserSessions`), `SearchUsers` and `ManageUsers` (every method `@PreAuthorize("hasAuthority('USER_MANAGE')")`),
  `JdbcUserAdminStore`. Roles and ban or mute reuse the IDN-10 and IDN-16 endpoints unchanged. No migration, no new event.
- Search: one page query plus one count query; roles of the page in one `IN (...)` query; the `banned` and `muted` flags are
  `EXISTS` sub-selects in the page query. `q` escapes `%`, `_` and `!`; the e-mail and handle match by prefix, the display
  name by `ILIKE` contains. `DELETED` accounts show only with `status=DELETED` (their `email` and `handle` are null).
  Bad `q` (1 character), `role`, `status`, `sanction`, `page` or `size` answer `400 VALIDATION_FAILED`.
- Detail: sessions through `ManageSessions.list` (live ones, the IP shown to Administrators only), TOTP state through
  `TotpStore.isEnabled`, the sanction history (active and past, newest first, at most 50) through the store; `oauthLinks`
  is in the response and the UI; filled from `identity.oauth_links` (`UserAdminStore.oauthLinksOf`) in the IDN-08 integration.
- Actions: resend verification (`409 ALREADY_VERIFIED` when `email_verified_at` is set; no hourly limit; reuses
  `VerificationReissuer`, audit `user.verification-resent`); reset TOTP (`TotpStore.delete` plus
  `RefreshTokenStore.revokeAllSessions`, `409 TOTP_NOT_ENABLED`, audit `user.totp-reset`); revoke sessions (audit
  `session.all-revoked`, actor = the Administrator, idempotent `204`).
- Frontend (admin chunk): `features/admin/users` with `UsersPage` (search box, role, status and sanction filters,
  server-paged table), `UserDetailPage` (tabs Roles, Sessions, Logins and TOTP, Sanctions), dialogs for roles, ban, mute and
  the confirmations for unban, unmute, resend, reset TOTP and revoke sessions; menu item "Users" behind `USER_MANAGE`;
  `api.ts` regenerated.
- Tests: `UserAdminControllerTest` (14, web slice, the five cases per endpoint), `UserAdminIT` (13, PostgreSQL: each
  filter and `q`, wildcards, paging, detail, each action's rows, event and audit entry, forbidden, not found, conflict),
  Vitest `UsersPage` (4) and `UserDetailPage` (14).
- Verified 2026-12-10 on the work machine: `(cd backend && ./mvnw -B clean verify -Dit.requireDocker=true -Dmodule=identity)`
  green (125 integration tests, 0 failures); `spotless:check` clean; frontend `format:check`, `lint`, `typecheck`, `test`
  (172) and `build` (bundle check) green.
- Deviations: (1) `errorMessages.ts` had no `LAST_ADMINISTRATOR` or `ALREADY_VERIFIED`; both added. (2) The resend uses
  `email_verified_at IS NULL` as "unverified" (not the status), so a `DELETION_SCHEDULED` account without a verified address
  can be re-sent too. (3) Reset TOTP on the Administrator's own account is allowed (it ends their own sessions).
- Follow-ups: `oauthLinks` is filled from `identity.oauth_links` (closed in the IDN-08 integration, tested in
  `UserAdminIT`); IDN-13
  adds `sanctions` and `totpEnabled` to the data export, not touched here.
