# IDN-07 — Change password and email

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ notification subscriber, + frontend) |
| Status | Planned |
| Depends on | IDN-04, NTF-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-07 |

## 1. Goal

A logged-in member changes the password with the current one, and changes the email address through a link sent to the
new address, with a notice to the old one.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| PUT | `/api/v1/me/password` | authenticated | `{currentPassword, newPassword}` | `204` | `400 VALIDATION_FAILED`, `400 CURRENT_PASSWORD_INVALID`, `400 PASSWORD_TOO_WEAK`, `409 PASSWORD_NOT_SET`, `429 RATE_LIMITED` |
| POST | `/api/v1/me/email-change` | authenticated | `{newEmail, currentPassword}` | `202` | `400 VALIDATION_FAILED`, `400 EMAIL_UNCHANGED`, `400 CURRENT_PASSWORD_INVALID`, `409 PASSWORD_NOT_SET`, `429 RATE_LIMITED` |
| POST | `/api/v1/auth/email-change/confirm` | public | `{token}` | `204` | `400 VALIDATION_FAILED`, `400 TOKEN_INVALID`, `409 EMAIL_TAKEN` |

## 3. Rules and acceptance criteria

- [ ] Password change needs the current one and revokes the other sessions; email change sends a link to the new address
      and a notice to the old one; the change applies only after the link
- [ ] Wrong current password: counter `password:acct:<id>` 5 per 15 min, counted before the check (a stolen session cannot
      guess); over → `429` (derived)
- [ ] Password change: policy of IDN-01, new hash, every session of the account except `sid` revoked; audit
      `user.password-changed` (derived)
- [ ] OAuth-only account (no credential): `409 PASSWORD_NOT_SET`; it sets a first password through "Forgot password"
      (plan decision 25) (derived)
- [ ] Email change request: new address lower-cased and validated; equal to the current → `400 EMAIL_UNCHANGED`; held by
      another live account → `202` and `identity.user.registration-repeated` to the new address, no link (plan decision
      26); otherwise earlier unused `CHANGE_EMAIL` tokens expired, a new one (24 h, `data {newEmail}`) and
      `identity.user.email-change-requested`, link `APP_PUBLIC_URL/confirm-email-change#token=<raw>` (derived)
- [ ] Confirm: consume the token; the address taken meanwhile → `409 EMAIL_TAKEN` (also via `users_email_live_uq` by
      name); else `email` = new, `email_verified_at` = now, a pending account becomes `ACTIVE`; `identity.user.changed`
      `{changed: ["email"]}`; audit `user.email-changed` with no address in `before`/`after` (derived)
- [ ] Slice B: the notification subscriber handles `identity.user.email-change-requested` → `ACCOUNT_EMAIL_CHANGE_CONFIRM`
      to the new address and `ACCOUNT_EMAIL_CHANGE_NOTICE` to the old one (`newEmailMasked` like `j***@example.com`)
      (derived)
- [ ] ARCHITECTURE §7.1: add the email-change token (24 h) (derived, gap 3)
- [ ] Tests: each endpoint's success, validation, wrong current password, `PASSWORD_NOT_SET`, limit; email taken by
      another account (no token, the repeated event); confirm success, invalid token, race (`EMAIL_TAKEN`); the subscriber
      sends two emails once on a duplicate delivery

## 4. Data and events

No migration (`one_time_tokens` has `CHANGE_EMAIL` and `data`). Events (ADR 0025): `identity.user.email-change-requested`
v1 sensitive `{userId, oldEmail, newEmail, displayName, link, expiresAt}` (new row in ARCHITECTURE §6.4);
`identity.user.registration-repeated` (IDN-01); `identity.user.changed`; `identity.audit.recorded`.

## 5. Security

Both changes need the current password; the old address is always told. No address in logs or audit entries.

## 6. Frontend

`account` chunk: `/account/security` (`SecurityPage`, created here if IDN-05 left a stub): "Change password" and "Change
email" forms (react-hook-form + zod); an OAuth-only account sees "Set a password" linking to `/forgot-password`. `auth`
chunk: `/confirm-email-change` (`ConfirmEmailChangePage`, token from the fragment).

## 7. Result

