# IDN-10 — Roles and permissions

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity |
| Status | Planned |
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

- [ ] Roles ADMIN, MODERATOR, AUTHOR, MEMBER, combinable; role → permission map in code, tested; every staff endpoint checks
      a permission; role changes audited and published as `identity.user.changed`; the last Administrator cannot lose the
      role
- [ ] `Permission` enum and `RolePermissions` (domain, no Spring). Phase 1 permissions: `FORUM_PARTICIPATE`, `JOURNAL_USE`
      (MEMBER, only when the email is verified, plan decision 16); `USER_MUTE`, `SANCTION_VIEW` (MODERATOR, ADMIN);
      `USER_MANAGE`, `USER_BAN`, `ROLE_ASSIGN`, `AUDIT_READ` (ADMIN). Named now for later phases (ARCHITECTURE §3.2):
      `POST_WRITE`, `POST_SUBMIT`, `POST_IMAGE_UPLOAD` (AUTHOR, ADMIN); `MODERATION_QUEUE`, `FORUM_MODERATE`, `REPORT_READ`
      (MODERATOR, ADMIN); `POST_PUBLISH`, `SITE_SETTINGS`, `NEWSLETTER_SEND`, `REDIRECT_MANAGE`, `TEMPLATE_EDIT`,
      `EMAIL_HEALTH` (ADMIN) (derived)
- [ ] `PermissionsFor(roles, emailVerified, mfaPassed)`: staff permissions (every permission except `FORUM_PARTICIPATE`
      and `JOURNAL_USE`) only when `mfaPassed`; the result fills the token's `perms` (derived, plan decision 17)
- [ ] `JwtAuthenticationConverter`: `perms` → authorities, `roles` kept as a claim (never used for `hasAuthority`)
      (derived, CODING_RULES → Security)
- [ ] `MfaRequiredFilter`: a token with `mfa: false` whose `roles` hold a staff role gets `403 MFA_REQUIRED` outside
      `/api/v1/me/**`, `/api/v1/auth/**`, `/api/v1/public/**` (derived, ADR 0008)
- [ ] MEMBER is always kept (a request without it adds it); unknown role → `400` (derived)
- [ ] Last Administrator: in one transaction, lock the `ADMIN` rows of `user_roles` (`FOR UPDATE`), count accounts with
      ADMIN that are not `DELETED`; removing the last → `409 LAST_ADMINISTRATOR`; a two-thread test (two Administrators
      removing each other at once → one succeeds) (derived)
- [ ] The change takes effect at the account's next token (refresh recomputes `roles` and `perms`); no session revoked
      (derived)
- [ ] Unchanged roles → `200`, no event, no audit (derived)
- [ ] Test helper `TestTokens` (src/test) mints tokens with chosen roles, perms and `mfa` through `AccessTokenIssuer`
      (derived)
- [ ] Endpoint tests: success (event + audit row in the outbox), validation, forbidden (MODERATOR, and ADMIN with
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

