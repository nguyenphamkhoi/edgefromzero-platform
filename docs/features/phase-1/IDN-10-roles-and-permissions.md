# IDN-10 — Roles and permissions

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity |
| Status | Done |
| Depends on | IDN-01, IDN-17 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-10 |

## 1. Goal

Every account has combinable roles; code authorises by permission from one tested map; an Administrator changes roles,
audited, and the last Administrator keeps the role.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| PUT | `/api/v1/admin/users/{id}/roles` | `ROLE_ASSIGN` (`mfa: true`) | `{roles: ["MEMBER","MODERATOR",…]}` | `200 {userId, roles}` | `400 VALIDATION_FAILED`, `403 FORBIDDEN`, `403 MFA_REQUIRED`, `404 NOT_FOUND`, `409 LAST_ADMINISTRATOR` |

## 3. Rules and acceptance criteria

- [x] Roles ADMIN, MODERATOR, AUTHOR, MEMBER, combinable; role → permission map in code, tested; every staff endpoint checks
      a permission; role changes audited and published as `identity.user.changed`; the last Administrator cannot lose the
      role
- [x] `Permission` enum and `RolePermissions` (domain, no Spring). Phase 1 permissions: `FORUM_PARTICIPATE`, `JOURNAL_USE`
      (MEMBER, only when the email is verified, plan decision 16); `USER_MUTE`, `SANCTION_VIEW` (MODERATOR, ADMIN);
      `USER_MANAGE`, `USER_BAN`, `ROLE_ASSIGN`, `AUDIT_READ` (ADMIN). Named now for later phases (ARCHITECTURE §3.2):
      `POST_WRITE`, `POST_SUBMIT`, `POST_IMAGE_UPLOAD` (AUTHOR, ADMIN); `MODERATION_QUEUE`, `FORUM_MODERATE`, `REPORT_READ`
      (MODERATOR, ADMIN); `POST_PUBLISH`, `SITE_SETTINGS`, `NEWSLETTER_SEND`, `REDIRECT_MANAGE`, `TEMPLATE_EDIT`,
      `EMAIL_HEALTH` (ADMIN) (derived)
- [x] `PermissionsFor(roles, emailVerified, mfaPassed)`: staff permissions (every permission except `FORUM_PARTICIPATE`
      and `JOURNAL_USE`) only when `mfaPassed`; the result fills the token's `perms` (derived, plan decision 17)
- [x] `JwtAuthenticationConverter`: `perms` → authorities, `roles` kept as a claim (never used for `hasAuthority`)
      (derived, CODING_RULES → Security)
- [x] `MfaRequiredFilter`: a token with `mfa: false` whose `roles` hold a staff role gets `403 MFA_REQUIRED` outside
      `/api/v1/me/**`, `/api/v1/auth/**`, `/api/v1/public/**` (derived, ADR 0008)
- [x] MEMBER is always kept (a request without it adds it); unknown role → `400` (derived)
- [x] Last Administrator: in one transaction, lock the `ADMIN` rows of `user_roles` (`FOR UPDATE`), count accounts with
      ADMIN that are not `DELETED`; removing the last → `409 LAST_ADMINISTRATOR`; a two-thread test (two Administrators
      removing each other at once → one succeeds) (derived)
- [x] The change takes effect at the account's next token (refresh recomputes `roles` and `perms`); no session revoked
      (derived)
- [x] Unchanged roles → `200`, no event, no audit (derived)
- [x] Test helper `TestTokens` (src/test) mints tokens with chosen roles, perms and `mfa` through `AccessTokenIssuer`
      (derived)
- [x] Endpoint tests: success (event + audit row in the outbox), validation, forbidden (MODERATOR, and ADMIN with
      `mfa: false` → `MFA_REQUIRED`), not found, `LAST_ADMINISTRATOR`; unit tests of the map for every role and the
      verified/mfa variants

## 4. Data and events

No migration (`user_roles` exists, IDN-01). Events: `identity.user.changed` v1 `{userId, changed: ["roles"]}` (no
subscriber in Phase 1; forum in Phase 2); `identity.audit.recorded` (OPS-02 contract) action `user.roles-changed`, target
`user`/`<id>`, `before {roles}`, `after {roles}`. ARCHITECTURE §6.4 row of `identity.user.changed` gets its payload.

## 5. Security

Permission check on the application method (`@PreAuthorize("hasAuthority('ROLE_ASSIGN')")`); audited with the actor's
IP (OPS-05 resolver).

## 6. Frontend

No page (the role editor is ADM-01's). `<Can>` (OPS-03) reads `perms`; add the `MFA_REQUIRED` message and, on that code,
a redirect to `/account/security#totp` once IDN-09 exists.

## 7. Result

Slice A done (no frontend slice).

- Domain (`identity.role.domain`): `Permission` (20 names, `isStaff()`), `RolePermissions` (map, `permissionsFor(roles,
  emailVerified, mfaPassed)`, `permissionNames`), `RoleSet` (adds MEMBER, refuses unknown names).
- Application: `ChangeRoles` (`@PreAuthorize("hasAuthority('ROLE_ASSIGN')")`, one transaction: roles, `identity.user.changed`
  v1 `{userId, changed: ["roles"]}`, audit `user.roles-changed` with before/after roles and the actor's IP), `RoleStore` port,
  `JdbcRoleStore` (locks the `ADMIN` rows `FOR UPDATE ORDER BY user_id`, counts live Administrators), `LastAdministratorException`
  (`LAST_ADMINISTRATOR`, 409). Api: `PUT /api/v1/admin/users/{id}/roles` (`RoleController`; operation `setRoles`, schemas
  `RolesRequest`, `RolesResponse`).
- Common: `MfaRequiredFilter` (not a bean; `SecurityConfig` adds it after the rate-limit filter) and
  `CommonErrorCode.MFA_REQUIRED` (403). The authorities converter (`perms`, no prefix) was already in `TokenConfig`.
- Tests: `RolePermissionsTest`, `ChangeRolesTest`, `RoleControllerTest` (real tokens and chain, real `ChangeRoles` over
  `FakeRoleStore`: success, validation, forbidden, `MFA_REQUIRED`, 401, not found, `LAST_ADMINISTRATOR`, unchanged roles),
  `MfaRequiredFilterTest`; helpers `TestTokens`, `TestKeys`, `FakeRoleStore`. `RoleChangeIT` (rows, outbox rows in the
  transaction, two Administrators removing each other: one 200 and one 409) is written and skipped without Docker.
- Deviations: (1) `MfaRequiredFilter` lives in `common.web` (it reads only the token's `roles` and `mfa` claims, so common
  needs no identity code) and is created by `SecurityConfig`, so no existing web-slice test needs a new bean.
  (2) `MFA_REQUIRED` is a `CommonErrorCode`, since the filter is in common. (3) An unknown role name is
  `400 VALIDATION_FAILED` raised by the application (the request holds strings). (4) An empty `roles` list is valid and
  means MEMBER only. (5) A deleted account is `404`. (6) The last-Administrator check runs only when the request removes
  ADMIN from an account that holds it. (7) The login that fills `perms` is IDN-03; until then `RolePermissions` is
  covered by unit tests and `TestTokens`.
- `ADMIN_ENTRY_PERMS` in `frontend/src/app/router.tsx` (`USER_MANAGE`, `POST_PUBLISH`, `FORUM_MODERATE`, `SITE_SETTINGS`,
  `AUDIT_READ`) are all defined here. A Moderator enters through `FORUM_MODERATE`; an Author holds none of the five,
  so the admin entry stays closed to Authors until a later phase gives them a page.
- Not run here (no Docker): `RoleChangeIT`.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
