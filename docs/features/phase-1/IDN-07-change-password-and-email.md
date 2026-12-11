# IDN-07 — Change password and email

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ notification subscriber, + frontend) |
| Status | Done |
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

- [x] Password change needs the current one and revokes the other sessions; email change sends a link to the new address
      and a notice to the old one; the change applies only after the link
- [x] Wrong current password: counter `password:acct:<id>` 5 per 15 min, counted before the check (a stolen session cannot
      guess); over → `429` (derived)
- [x] Password change: policy of IDN-01, new hash, every session of the account except `sid` revoked; audit
      `user.password-changed` (derived)
- [x] OAuth-only account (no credential): `409 PASSWORD_NOT_SET`; it sets a first password through "Forgot password"
      (plan decision 25) (derived)
- [x] Email change request: new address lower-cased and validated; equal to the current → `400 EMAIL_UNCHANGED`; held by
      another live account → `202` and `identity.user.registration-repeated` to the new address, no link (plan decision
      26); otherwise earlier unused `CHANGE_EMAIL` tokens expired, a new one (24 h, `data {newEmail}`) and
      `identity.user.email-change-requested`, link `APP_PUBLIC_URL/confirm-email-change#token=<raw>` (derived)
- [x] Confirm: consume the token; the address taken meanwhile → `409 EMAIL_TAKEN` (also via `users_email_live_uq` by
      name); else `email` = new, `email_verified_at` = now, a pending account becomes `ACTIVE`; `identity.user.changed`
      `{changed: ["email"]}`; audit `user.email-changed` with no address in `before`/`after` (derived)
- [x] Slice B: the notification subscriber handles `identity.user.email-change-requested` → `ACCOUNT_EMAIL_CHANGE_CONFIRM`
      to the new address and `ACCOUNT_EMAIL_CHANGE_NOTICE` to the old one (`newEmailMasked` like `j***@example.com`)
      (derived)
- [x] ARCHITECTURE §7.1: add the email-change token (24 h) (derived, gap 3)
- [x] Tests: each endpoint's success, validation, wrong current password, `PASSWORD_NOT_SET`, limit; email taken by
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


Built on `feat/IDN-07-change-password-and-email`, verified 2026-12-10 on the work machine (Docker).

- Identity (`accountchange`): `ChangePassword` (policy and BCrypt outside any transaction, then `Writer` in one transaction:
  new hash, `RefreshTokenStore.revokeOtherSessions` keeping the token's `sid`, audit `user.password-changed`);
  `RequestEmailChange` (address lower-cased and validated, `EMAIL_UNCHANGED`, then `Issuer` in one transaction: a free
  address expires earlier unused `CHANGE_EMAIL` tokens, stores a 24-hour token with `data {newEmail}` and publishes the
  sensitive `identity.user.email-change-requested`; an address of another live account publishes
  `identity.user.registration-repeated` to the holder and no token; the answer is `202` either way);
  `ConfirmEmailChange` (one transaction: `OneTimeTokenStore.consumeWithData`, row lock on the account, `EMAIL_TAKEN` from a
  lookup or from `users_email_live_uq`, address stored verified, a pending account becomes `ACTIVE`,
  `identity.user.changed ["email"]` (plus `"status"`), audit `user.email-changed` without any address);
  `CurrentPasswordGate` shared by both requests (counter `password:acct:<id>` 5 per 15 minutes counted before the check, a
  right password gives its attempt back, `PASSWORD_NOT_SET`, deleted account `UNAUTHENTICATED`);
  `AccountChangeController` (`PUT /api/v1/me/password`, `POST /api/v1/me/email-change`,
  `POST /api/v1/auth/email-change/confirm`). New error codes `CURRENT_PASSWORD_INVALID`, `PASSWORD_NOT_SET`,
  `EMAIL_UNCHANGED`, `EMAIL_TAKEN`. No migration.
- Notification: `EmailChangeSubscribers` with two subscribers on the one event (`notification.email-change-confirm-email`
  sends `ACCOUNT_EMAIL_CHANGE_CONFIRM` to the new address, `notification.email-change-notice-email` sends
  `ACCOUNT_EMAIL_CHANGE_NOTICE` with the masked address to the old one), both `sendNow`, so each email has its own inbox row.
- Docs: ARCHITECTURE §6.4 (new event row; `registration-repeated`, `user.changed` and audit rows extended) and §7.1
  (email-change token 24 h), DATABASE.md (`one_time_tokens`). No new variable, no new waiting row.
- Frontend: `/account/security` gets "Change password" and "Change email" forms (react-hook-form + zod, field messages for
  `CURRENT_PASSWORD_INVALID`, `PASSWORD_TOO_WEAK`, `EMAIL_UNCHANGED`; a banner for the rest); `/confirm-email-change`
  (`ConfirmEmailChangePage`, token from the fragment, posted once) in the `auth` chunk; error messages for the four new
  codes; `frontend/src/shared/types/api.ts` regenerated.
- Tests: identity `AccountChangeTest` (unit, both requests and the confirm), `AccountChangeControllerTest` (web slice with
  real tokens: success, validation, no token, each error code, `429` with `Retry-After`), `AccountChangeIT` 19 (rows,
  revoked sessions, counters, tokens, outbox and audit events, no address in the audit entry; two accounts confirming the
  same address at once give one `204` and one `409`; the same token twice at once gives one `204` and one `400` and one
  event); notification `EmailChangeSubscribersTest` and `EmailChangeSubscribersIT` (duplicate delivery sends each email
  once). Frontend `SecurityPage.test.tsx` (6 more), `ConfirmEmailChangePage.test.tsx` 4, `schemas.test.ts` 6.
- Checks: `./mvnw clean verify -Dit.requireDocker=true -Dmodule=identity` green (358 unit, 86 integration);
  `-Dmodule=notification` green; `spotless:check` green; frontend `format:check`, `lint`, `typecheck`, `test` (117) and
  `build` (bundle check) green.
- Deviations: (1) "Set a password" for an OAuth-only account is shown when a request answers `409 PASSWORD_NOT_SET`, not
  from the start: no endpoint tells the SPA whether the account has a password and no OAuth account exists yet (IDN-08);
  the page shows both forms to every member. (2) The password change audit entry holds `after {revokedSessions}` (a count)
  and the email change `after {emailVerified}`; neither holds an address. (3) The two emails of the request are two
  subscribers of one event (own inbox rows) instead of one handler, following IDN-06.
