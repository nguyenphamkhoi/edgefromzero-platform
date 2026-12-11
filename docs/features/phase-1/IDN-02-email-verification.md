# IDN-02 — Email verification

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Done |
| Depends on | IDN-01, IDN-10 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-02 |

## 1. Goal

A new member proves their address with the emailed link and becomes `ACTIVE`; anyone can ask for a new link without
learning whether the address is registered.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/verify-email` | public | `{token}` | `204` | `400 VALIDATION_FAILED`, `400 TOKEN_INVALID` |
| POST | `/api/v1/auth/verify-email/resend` | public | `{email}` | `202` always | `400 VALIDATION_FAILED` |

## 3. Rules and acceptance criteria

- [x] Single-use link valid 24 h; status → `ACTIVE`; resend always `202`, at most 3/hour/account; an unverified account can
      log in but cannot post or open the journal
- [x] The token is consumed by one conditional `UPDATE … SET used_at = now() WHERE token_hash = ? AND purpose =
      'VERIFY_EMAIL' AND used_at IS NULL AND expires_at > now()`; zero rows → `400 TOKEN_INVALID` (unknown, used, expired
      alike) (derived, ADR 0006)
- [x] Verified: `email_verified_at` set, status `PENDING_VERIFICATION` → `ACTIVE` (an aggregate method; other statuses
      unchanged); publishes `identity.user.changed` `{changed: ["status"]}` (derived)
- [x] Resend: unknown email, already verified, or over the limit (`resend:acct:<id>` counter, 3/hour, counted before) →
      still `202` with nothing sent; otherwise earlier unused `VERIFY_EMAIL` tokens of the account are expired and a new one
      issued (`identity.user.verification-requested`, as IDN-01) (derived)
- [x] Resend spends one BCrypt check when the email is unknown, so the time does not reveal it (derived, CODING_RULES)
- [x] "Can log in but cannot post or open the journal": the token of an unverified account lacks `FORUM_PARTICIPATE` and
      `JOURNAL_USE` (IDN-10 map); asserted in IDN-03's login test (derived, plan decision 16)
- [x] Endpoint tests: verify success, validation, used token, expired token (clock), resend for unknown/verified/over-limit
      (all `202`, no event), resend success (event, old token unusable)

## 4. Data and events

No migration. Events: `identity.user.verification-requested` (IDN-01), `identity.user.changed`. The notification
subscriber exists (IDN-01 slice B).

## 5. Security

Anonymous endpoints answer the same for every refusal. Tokens: 256 random bits, only the SHA-256 hash stored.

## 6. Frontend

`auth` chunk: `/verify-email` (`VerifyEmailPage`) reads `#token=` from the fragment, posts it once, shows "Email
verified" with a login link or "This link is invalid or expired" with the resend form; `/verify-email/resend`
(`ResendVerificationPage`, also linked from the login page and from the account menu while unverified).

## 7. Result

Status: `Done`. All criteria are built and tested; the ITs ran on the work machine (Docker) on 2026-12-10 and in CI. The
"unverified account lacks `FORUM_PARTICIPATE` and `JOURNAL_USE`" assertion is IDN-03's login test.

- Backend (identity `emailverification`): `POST /auth/verify-email` (`204`, `400 VALIDATION_FAILED`, `400 TOKEN_INVALID`) and
  `POST /auth/verify-email/resend` (`202` always, `400 VALIDATION_FAILED`). The token (256 bits, SHA-256 hash only) is
  consumed by one conditional `UPDATE ... RETURNING user_id`. Verify publishes `identity.user.changed {changed:["status"]}`
  only on `PENDING_VERIFICATION` -> `ACTIVE`. Resend publishes `identity.user.verification-requested`, at most 3/hour/account
  (`resend:acct:<id>`, counted before) and spends one BCrypt check for an unknown address. No migration, no new event type.
  Touched: `AccountRegistrar`, `IdentityErrorCode`, `RegistrationEvents`, `AccountStatus`, `AttemptKeys`, `OneTimeTokenStore`
  (+ JDBC), `RegisterAccountTest`, `DATABASE.md`, `ARCHITECTURE.md`, generated `api.ts`.
- Frontend (`auth` chunk): `/verify-email` (`VerifyEmailPage`, reads `#token=`, posts once, "Email verified" + login link, or
  "This link is invalid or expired" + the resend form; focus moves to the heading) and `/verify-email/resend`
  (`ResendVerificationPage`, shares `ResendVerificationForm`). `api.ts` hooks `useVerifyEmail` / `useResendVerification`
  with `authKeys`; `TOKEN_INVALID` in `shared/api/errorMessages.ts`; `resendVerificationSchema`; route and group wiring;
  tests `VerifyEmailPage.test.tsx` (5); a stub-mode Playwright case in `e2e/smoke.spec.ts`.
- Commands: `./mvnw clean verify -Dmodule=identity` green (198 unit + web tests; 32 ITs skipped, 8 new `EmailVerificationIT`
  incl. an 8-thread single-winner test); `spotless` green; `gen-api` run. Frontend `format:check`, `lint`, `typecheck`,
  `test` (50 passed), `build` (bundle check ok) all green.
- Not run here: `EmailVerificationIT` and the other ITs (no Docker); the Playwright case (no browser for macOS 13).
- Deviations: (1) consume/expiry use the injected `Clock`, not SQL `now()`. (2) Resend expires old tokens by setting
  `expires_at` = now. (3) A `DELETION_SCHEDULED` account: verify sets `email_verified_at`, status unchanged, no event.
  (4) The token of a `DELETED` account gives `TOKEN_INVALID` and the consume is rolled back. (5)
  `AccountRegistrar.VERIFICATION_LIFETIME` is public for reuse. (6) Resend has only the per-account limit, no per-IP limit.
  (7) Frontend: the login-page link and the account-menu link to the resend page are not added: the login page is a
  placeholder until IDN-03 and the menu has no verified flag yet; both belong to IDN-03.
- Follow-ups: re-verify with Docker: `(cd backend && ./mvnw clean verify -Dmodule=identity -Dit.requireDocker=true)`; IDN-03
  adds the login-page link and the permission assertion for an unverified account.
- Commit: not committed (the orchestrator commits).
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
