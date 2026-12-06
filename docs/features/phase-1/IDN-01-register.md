# IDN-01 — Register

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ notification subscriber, + frontend) |
| Status | Planned |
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

- [ ] `POST /api/v1/auth/register` (email, password, display name, handle); email unique case-insensitive; handle 3–20 of
      `[a-z0-9_]`, unique, reserved words refused; password ≥ 10 characters and not in the common-password list; status
      `PENDING_VERIFICATION`, role MEMBER; honeypot; 5/hour/IP; the same answer whether or not the email exists (an
      existing address gets an "you already have an account" email instead)
- [ ] Email trimmed and lower-cased, ≤ 254, a valid address; display name trimmed, 1–50 characters, plain text; password
      ≤ 128 characters (derived)
- [ ] Reserved handles: a list in code (`admin`, `administrator`, `api`, `auth`, `account`, `me`, `root`, `system`,
      `support`, `help`, `moderator`, `staff`, `edgefromzero`, `deleted`, `null`, `undefined`, `login`, `register`,
      `settings`, `forum`, `journal`, `posts`, `series`, `topics`, `media`) (derived)
- [ ] Common passwords (plan decision 29): `identity/common-passwords.txt` resource, 10 000 lower-cased entries with a
      header line naming the source and licence; compared lower-cased (derived)
- [ ] Limit 5/hour/IP: key `register:ip:<ip>` in `identity.attempt_counters`, counted **before** any check with one
      `INSERT … ON CONFLICT … RETURNING count` (window reset in the same statement); over → `429` with `Retry-After`
      (derived, ADR 0006)
- [ ] Honeypot `website` non-empty → `202`, nothing stored, nothing sent (derived, ADR 0012)
- [ ] `CaptchaVerifier` port in `common.captcha` with the no-op adapter (`CAPTCHA_PROVIDER` unset); register calls it
      (derived, ADR 0012)
- [ ] The same answer and similar time: an existing email still hashes the password with BCrypt (cost 12) and answers
      `202`; it publishes `identity.user.registration-repeated` instead of creating anything (derived)
- [ ] A concurrent duplicate is caught by `users_email_live_uq` / `users_handle_live_uq` and translated by constraint name
      (email → the "repeated" path, handle → `409 HANDLE_TAKEN`) (derived)
- [ ] New account: `users` row (status `PENDING_VERIFICATION`, `trust_level` 0), `user_roles` MEMBER, `credentials`
      BCrypt hash; a `VERIFY_EMAIL` one-time token (24 h, SHA-256 hash stored), the link
      `APP_PUBLIC_URL/verify-email#token=<raw>` (plan decision 21) (derived)
- [ ] Slice B: notification subscribers `notification.account-email` for `identity.user.verification-requested` →
      `ACCOUNT_VERIFY_EMAIL` and `identity.user.registration-repeated` → `ACCOUNT_ALREADY_REGISTERED`, both through
      `sendNow` with `transactional = false` (derived, ADR 0025)
- [ ] Endpoint tests: success, validation error, reserved handle, taken handle (`409`), existing email (`202`, no row, the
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

