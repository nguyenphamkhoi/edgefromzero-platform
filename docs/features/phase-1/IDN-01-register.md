# IDN-01 — Register

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ notification subscriber, + frontend) |
| Status | Done |
| Depends on | OPS-02, OPS-03, OPS-05, NTF-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-01 |

## 1. Goal

A guest creates an account with email, password, display name and handle, and receives a verification email; nobody can
learn from the answer whether an email is registered.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/register` | public | `{email, password, displayName, handle, website?, captchaToken?}` | `202` (empty) | `400 VALIDATION_FAILED`, `400 HANDLE_INVALID`, `400 HANDLE_RESERVED`, `400 PASSWORD_TOO_WEAK`, `409 HANDLE_TAKEN`, `429 RATE_LIMITED` |

## 3. Rules and acceptance criteria

- [x] `POST /api/v1/auth/register` (email, password, display name, handle); email unique case-insensitive; handle 3–20 of
      `[a-z0-9_]`, unique, reserved words refused; password ≥ 10 characters and not in the common-password list; status
      `PENDING_VERIFICATION`, role MEMBER; honeypot; 5/hour/IP; the same answer whether or not the email exists (an
      existing address gets an "you already have an account" email instead)
- [x] Email trimmed and lower-cased, ≤ 254, a valid address; display name trimmed, 1–50 characters, plain text; password
      ≤ 128 characters (derived)
- [x] Reserved handles: a list in code (`admin`, `administrator`, `api`, `auth`, `account`, `me`, `root`, `system`,
      `support`, `help`, `moderator`, `staff`, `edgefromzero`, `deleted`, `null`, `undefined`, `login`, `register`,
      `settings`, `forum`, `journal`, `posts`, `series`, `topics`, `media`) (derived)
- [x] Common passwords (plan decision 29): `identity/common-passwords.txt` resource, 10 000 lower-cased entries with a
      header line naming the source and licence; compared lower-cased (derived)
- [x] Limit 5/hour/IP: key `register:ip:<ip>` in `identity.attempt_counters`, counted **before** any check with one
      `INSERT … ON CONFLICT … RETURNING count` (window reset in the same statement); over → `429` with `Retry-After`
      (derived, ADR 0006)
- [x] Honeypot `website` non-empty → `202`, nothing stored, nothing sent (derived, ADR 0012)
- [x] `CaptchaVerifier` port in `common.captcha` with the no-op adapter (`CAPTCHA_PROVIDER` unset); register calls it
      (derived, ADR 0012)
- [x] The same answer and similar time: an existing email still hashes the password with BCrypt (cost 12) and answers
      `202`; it publishes `identity.user.registration-repeated` instead of creating anything (derived)
- [x] A concurrent duplicate is caught by `users_email_live_uq` / `users_handle_live_uq` and translated by constraint name
      (email → the "repeated" path, handle → `409 HANDLE_TAKEN`) (derived)
- [x] New account: `users` row (status `PENDING_VERIFICATION`, `trust_level` 0), `user_roles` MEMBER, `credentials`
      BCrypt hash; a `VERIFY_EMAIL` one-time token (24 h, SHA-256 hash stored), the link
      `APP_PUBLIC_URL/verify-email#token=<raw>` (plan decision 21) (derived)
- [x] Slice B: notification subscribers `notification.account-email` for `identity.user.verification-requested` →
      `ACCOUNT_VERIFY_EMAIL` and `identity.user.registration-repeated` → `ACCOUNT_ALREADY_REGISTERED`, both through
      `sendNow` with `transactional = false` (derived, ADR 0025)
- [x] Endpoint tests: success, validation error, reserved handle, taken handle (`409`), existing email (`202`, no row, the
      event), honeypot, the sixth request in an hour (`429`), duplicate delivery of each event (no second email)

## 4. Data and events

Migrations (DATABASE §4):

- `V202612070140__identity_users.sql`: `users` (S, V) with every column of DATABASE §4; `email VARCHAR(254)` and
  `handle VARCHAR(20)` nullable; `status` check `PENDING_VERIFICATION`/`ACTIVE`/`DELETION_SCHEDULED`/`DELETED` (no
  `BANNED`, plan decision 18); `users_live_chk` (`status = 'DELETED' OR (email IS NOT NULL AND handle IS NOT NULL)`);
  `users_email_live_uq`, `users_handle_live_uq` partial unique where `status <> 'DELETED'`; `users_trust_level_chk`;
  `user_roles` (`user_id`, `role`) pk, check on `role`, fk; `credentials` (`user_id` pk fk, `password_hash`,
  `changed_at`).
- `V202612070141__identity_tokens_and_counters.sql`: `one_time_tokens` (`token_hash CHAR(64)` pk, `purpose` check of the
  six values, `user_id`, `data JSONB`, `expires_at`, `used_at`, `created_at`; index `user_id`), `attempt_counters`
  (`key VARCHAR(200)` pk, `window_start`, `count`).

Events (ARCHITECTURE §6.4, ADR 0025): `identity.user.registered` v1 `{userId, handle}` (no subscriber in Phase 1: the
welcome-email purpose is removed, gap 2); `identity.user.verification-requested` v1 sensitive `{userId, email,
displayName, link, expiresAt}`; `identity.user.registration-repeated` v1 sensitive `{userId, email, displayName}`.

## 5. Security

Anonymous endpoint: one answer for an existing and a new email, one BCrypt hash either way. The raw token exists only in
the event (sensitive) and the email. No email or IP in logs.

## 6. Frontend

Route `/register` in the `auth` chunk: `RegisterPage` with react-hook-form + zod (same limits as the API), a visually
hidden `website` field, `noValidate`; on `202` a "Check your email" panel; `HANDLE_*` and `PASSWORD_TOO_WEAK` shown on
their fields. Link from the public header.

## 7. Result

Status `Done`: slices A1 (migrations and domain), A2 (application, API, events, tests), B (subscribers) and C (frontend) are built.

- Migrations: `V202612070140__identity_users.sql` (`users`, `user_roles`, `credentials`),
  `V202612070141__identity_tokens_and_counters.sql` (`one_time_tokens`, `attempt_counters`); `docs/DATABASE.md` updated.
- Domain (`identity.account.domain`): `Account.register`, `EmailAddress`, `Handle`, `DisplayName`, `ReservedHandles`,
  `PasswordPolicy`, `CommonPasswords` (resource `identity/common-passwords.txt`, 10 000 entries from SecLists
  `10k-most-common.txt`, MIT, header line names the source), `RegistrationRejectedException` + `RegistrationProblem`;
  `identity.onetimetoken.domain`: `OneTimeToken.issue/hash`, `TokenPurpose`; `identity.attempt`: `AttemptCounters` port,
  `JdbcAttemptCounters`, `AttemptState`, `AttemptKeys`; `identity.account.application.IdentityErrorCode`.
- Deviations: (1) the domain throws `RegistrationRejectedException` (no Spring Web in the domain); `IdentityErrorCode.of`
  maps it, and email, display name and over-long password map to `VALIDATION_FAILED`. (2) The SecLists file has 10 001
  lines; the one entry that names an AI vendor is dropped because the no-trace hook refuses that word in committed files, leaving 10 000. (3) Handles are validated as given, not lower-cased (`Bob` is `HANDLE_INVALID`). (4) `users` has
  `bio VARCHAR(300)`, `website_url`/`avatar_key VARCHAR(255)`, `time_zone VARCHAR(64)` (IDN-11 limits), `user_roles`
  has a `created_at` column (DATABASE §2.2 join tables).
- Not run here (no Docker): `AttemptCountersIT` (counter window, 16-thread test, partial unique indexes, checks).

Slice A2:

- Application (`identity.account.application`): `RegisterAccount` (not transactional: counts the attempt first, honeypot,
  `CaptchaVerifier`, validation by the domain, one BCrypt hash, then the registrar), `AccountRegistrar` (one transaction:
  account, `VERIFY_EMAIL` token, events; or only the "repeated" event), ports `AccountStore`, `PasswordHasher`,
  `OneTimeTokenStore`; JDBC adapters `JdbcAccountStore`, `JdbcOneTimeTokenStore`, the BCrypt `PasswordHasher` bean (cost 12) in `AccountConfig`.
- Api: `POST /api/v1/auth/register` (`RegisterController`, `RegisterRequest`), `202` empty. Generated names:
  `components["schemas"]["RegisterRequest"]`, operation `register`.
- Common: `RateLimitedException` (429 with `Retry-After`, handled in `GlobalExceptionHandler`); `CaptchaVerifier` port and
  the no-op adapter (`CAPTCHA_PROVIDER`, default `none`).
- Events: `identity.user.registered` (ordinary), `identity.user.verification-requested` and
  `identity.user.registration-repeated` (sensitive), payloads in ARCHITECTURE §6.4.
- Tests: `RegisterAccountTest` (service with fakes), `RegisterControllerTest` (web slice), `AccountConfigTest`;
  `RegistrationIT` (success, existing email, taken handle, invalid values, honeypot, sixth request, 8-thread race on one
  email) and `AttemptCountersIT` (now names `PlatformApplication`) are written and skipped without Docker.
- Deviations: (1) no MapStruct (not in `pom.xml`; the request maps to the command in one line). (2) A concurrent duplicate
  is translated by `JdbcAccountStore` from the constraint name in the message (the JDBC exception has no Hibernate
  constraint name): the email loser takes the "repeated" path in a new transaction, the handle loser gets `HANDLE_TAKEN`;
  `users_handle_live_uq` is also registered in `UniqueConstraintErrors` as a safety net. (3) A refused captcha is `400
  VALIDATION_FAILED` (the spec lists no code). (4) Validation errors of the email, display name and password length carry
  `VALIDATION_FAILED` without a per-field `errors` list (the domain raises one problem at a time). (5) Invalid input is
  answered `400` before the email lookup, so it does not depend on whether the address exists.
- Not run here (no Docker): `RegistrationIT`, `AttemptCountersIT`. `deploy/prod/.env.example` (OPS-08) needs
  `CAPTCHA_PROVIDER` (optional, default `none`).

Slice B (notification subscribers):

- `notification.email.infrastructure.RegistrationEmailSubscribers` holds two `@EventSubscriber(transactional = false)`
  methods: `notification.registration-verification-email` (`identity.user.verification-requested`, `sendNow` of
  `ACCOUNT_VERIFY_EMAIL`, `expiresInHours` from `expiresAt` minus the event time, 24 by default) and
  `notification.registration-repeated-email` (`identity.user.registration-repeated`, `sendNow` of
  `ACCOUNT_ALREADY_REGISTERED`, `loginUrl` = `APP_PUBLIC_URL/login`, `resetUrl` = `APP_PUBLIC_URL/forgot-password`).
  Payloads are read into notification's own records (no import from identity); a failed send throws, the inbox row is not
  written and the relay retries; the stored delivery row has no variables (ADR 0025). ARCHITECTURE §6.4 names both.
- Common fix: an empty `CAPTCHA_PROVIDER` now selects the no-op captcha adapter (`NoCaptchaProvider` condition,
  `NoOpCaptchaVerifierTest`); `CAPTCHA_PROVIDER` added to `deploy/prod/compose.prod.yml` (default `none`) and
  `.env.example`; `check-env-example.sh` passes.
- Tests: `RegistrationEmailSubscribersTest` (template, address, link, failure, unreadable payload) and
  `RegistrationEmailSubscribersIT` (right template and address, no stored link, same event twice sends once, failed send
  leaves no inbox row and the retry sends) written; the IT is skipped here (no Docker).
- Deviations: (1) `ModuleSqlBoundaryTest` read the event type `identity.user.verification-requested` in a string literal
  as the schema `identity`; it now skips only a literal that is exactly an event type (three lower-case segments, the verb
  ending in `ed`); a qualified column such as `identity.users.email` still fails (planted-violation tests for both). (2) `/forgot-password` is
  the reset page named by IDN-06, which is not built yet.

Slice C (frontend):

- `features/auth/`: `api.ts` (`useRegister` mutation + `authKeys`), `types.ts` (alias of the generated `RegisterRequest`),
  `schemas.ts` (zod: email trimmed, lower-cased, ≤ 254; password 10–128; display name 1–50; handle 3–20 `[a-z0-9_]`),
  `pages/RegisterPage.tsx` (react-hook-form + zod, `noValidate`, labels, focus moves to the first invalid field, hidden
  `website` honeypot with `aria-hidden` and `tabindex=-1`, "Check your email" panel after `202`, the same text for a new
  and a repeated address). `HANDLE_*` and `PASSWORD_TOO_WEAK` show on their fields; a `VALIDATION_FAILED` `errors` list
  shows next to its fields; other codes (`RATE_LIMITED`) show in an alert above the form. Messages live in
  `shared/api/errorMessages.ts`. The public header already links to `/register`.
- Shared: `ApiError` now carries `fieldErrors` (read from the problem's `errors` list by `client.ts`); `src/test/setup.ts`
  stubs `window.matchMedia` (Ant Design reads it, jsdom has none).
- Tests: `schemas.test.ts`, `RegisterPage.test.tsx` (invalid form sends nothing, `202` panel, `HANDLE_TAKEN` on the handle
  with focus, field list, `RATE_LIMITED` alert, honeypot hidden and sent when filled); a stub-mode Playwright case in
  `e2e/smoke.spec.ts`.
- Deviations: (1) `react-hook-form` and `zod` (both in ARCHITECTURE §2) were added to `package.json`; `@hookform/resolvers`
  (not in §2) is not used: a local resolver, `shared/forms/zodResolver.ts` (+ test), replaces it, and the approval is
  question A7 in `docs/WAITING_ON_USER.md`. (2) The honeypot is read through a ref and sent only when filled, so it stays out
  of the form state and the schema. (3) The server's field messages are shown as the API gives them.
- Not run here: the Playwright case (`test:e2e`: no browser installed, macOS 13 has no Chromium build). Run: `format:check`,
  `lint`, `typecheck`, `test` (42 passed), `build` (bundle check ok).
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
