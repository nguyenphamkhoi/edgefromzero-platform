# IDN-06 — Forgot and reset password (+ the bootstrap Administrator)

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ notification subscriber, + frontend) |
| Status | Planned |
| Depends on | IDN-04, IDN-10, NTF-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-06; OPS-04 (bootstrap Administrator, plan decision 12) |

## 1. Goal

A member who forgot the password sets a new one through an emailed link; the first Administrator of an empty platform
receives an invitation link that sets the password the same way.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/password/forgot` | public | `{email}` | `202` always | `400 VALIDATION_FAILED` |
| POST | `/api/v1/auth/password/reset` | public | `{token, newPassword}` | `204` | `400 VALIDATION_FAILED`, `400 TOKEN_INVALID`, `400 PASSWORD_TOO_WEAK` |
| POST | `/api/v1/auth/invitation/accept` | public | `{token, password}` | `204` | `400 VALIDATION_FAILED`, `400 TOKEN_INVALID`, `400 PASSWORD_TOO_WEAK` |

## 3. Rules and acceptance criteria

- [ ] Always `202`; email only for an existing account, 3/hour/account; link 30 min, single use; reset revokes every session,
      clears the login limit and activates a pending account
- [ ] (From OPS-04) The first Administrator comes from `BOOTSTRAP_ADMIN_EMAIL` (invitation email to set the password)
- [ ] Forgot: unknown or `DELETED` email, or over `reset:acct:<id>` (3/hour, counted before) → `202`, nothing sent, one
      BCrypt check spent; otherwise earlier unused `RESET_PASSWORD` tokens expired, a new one (30 min) and
      `identity.user.password-reset-requested`, link `APP_PUBLIC_URL/reset-password#token=<raw>` (derived)
- [ ] An OAuth-only account (no credential) may use it: the reset creates the credential (plan decision 25) (derived)
- [ ] Reset (one transaction): consume the token (conditional `UPDATE`), password policy of IDN-01, new BCrypt hash
      (`credentials` upsert, `changed_at`), every session of the account revoked, `login:acct:<hash>` deleted, a
      `PENDING_VERIFICATION` account → `ACTIVE` with `email_verified_at` (the link proved the address); audit
      `user.password-reset` (actor = the account) (derived)
- [ ] Bootstrap (on `ApplicationReadyEvent`, idempotent): when `BOOTSTRAP_ADMIN_EMAIL` is set and no live account holds
      ADMIN — the live account with that email gets ADMIN added, or a new one is created (handle `efz_admin`, display name
      `Administrator`, roles ADMIN + MEMBER, `PENDING_VERIFICATION`, no credential); then, unless a live unused invitation
      exists, an `INVITATION` token (7 days) and `identity.user.invited`, link `APP_PUBLIC_URL/accept-invitation#token=<raw>`;
      audit `user.bootstrapped` (actor `system`) (derived)
- [ ] Accept: consume the `INVITATION` token, set the password, `ACTIVE`, `email_verified_at`; the Administrator then logs
      in and is sent to the TOTP setup (`mfa: false`, IDN-09) (derived)
- [ ] Slice B: the notification subscriber `notification.account-email` (IDN-01) handles
      `identity.user.password-reset-requested` → `ACCOUNT_RESET_PASSWORD` and `identity.user.invited` →
      `ACCOUNT_INVITATION` (derived)
- [ ] ARCHITECTURE §7.1 single-use tokens: add the invitation (7 days) (derived, gap 3); `BOOTSTRAP_ADMIN_EMAIL` in
      LOCAL_DEVELOPMENT.md (derived)
- [ ] Tests: forgot for known/unknown/over-limit (all `202`, event only for known); reset success (sessions revoked,
      counter cleared, pending → active, audit), used/expired token, weak password; bootstrap: empty database → account +
      invitation, second start → nothing new, an existing ADMIN → nothing; accept success and invalid token; duplicate
      delivery of each event

## 4. Data and events

No migration (`one_time_tokens` has `RESET_PASSWORD` and `INVITATION`). Events (ADR 0025, ARCHITECTURE §6.4):
`identity.user.password-reset-requested` v1 sensitive `{userId, email, displayName, link, expiresAt}`;
`identity.user.invited` v1 sensitive `{userId, email, link, expiresAt}` (new row); `identity.audit.recorded`.

## 5. Security

Anonymous endpoints answer the same for every refusal. Tokens only hashed. The bootstrap never runs while an
Administrator exists, so the variable cannot be used to take over a running site.

## 6. Frontend

`auth` chunk: `/forgot-password` (`ForgotPasswordPage`, "If an account exists, we sent a link"); `/reset-password`
(`ResetPasswordPage`, token from the fragment, new password twice); `/accept-invitation` (`AcceptInvitationPage`, the same
form, then to `/login`). "Forgot password?" link on the login page.

## 7. Result

