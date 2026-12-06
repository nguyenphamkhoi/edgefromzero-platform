# IDN-09 — Two-factor (TOTP)

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Planned |
| Depends on | IDN-03, IDN-10 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-09 |

## 1. Goal

A member (and every staff account, by force) turns on TOTP with any authenticator app; logging in then needs a code or a
recovery code, and staff permissions need a token that passed it.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/me/totp/setup` | authenticated (also `mfa: false` staff) | — | `200 {secret, otpauthUrl}` | `409 TOTP_ALREADY_ENABLED` |
| POST | `/api/v1/me/totp/confirm` | authenticated | `{code}` | `200 {recoveryCodes: [10]}` | `400 VALIDATION_FAILED`, `400 MFA_CODE_INVALID`, `409 TOTP_NOT_PENDING`, `429 RATE_LIMITED` |
| DELETE | `/api/v1/me/totp` | authenticated | `{code}` (TOTP or recovery code) | `204` | `400 MFA_CODE_INVALID`, `409 TOTP_NOT_ENABLED`, `409 TOTP_REQUIRED_FOR_STAFF`, `429 RATE_LIMITED` |
| GET | `/api/v1/me/totp` | authenticated | — | `200 {enabled, confirmedAt, recoveryCodesLeft}` | — |
| POST | `/api/v1/auth/login/totp` | public | `{mfaTicket, code}` | `200 {accessToken, expiresIn, mfaRequired: false}` + cookie | `400 VALIDATION_FAILED`, `401 MFA_TICKET_INVALID`, `401 MFA_CODE_INVALID`, `429 RATE_LIMITED` |

## 3. Rules and acceptance criteria

- [ ] ADR 0008: setup with Base32 secret and `otpauth://` link, confirmed by one code; 10 recovery codes shown once; RFC 6238
      vectors pass; a step is used once; required for staff (`mfa: false` tokens reach only `/me` and setup); disable needs
      a code
- [ ] TOTP on `javax.crypto.Mac` (HmacSHA1, 6 digits, 30 s, ±1 step); the RFC 6238 SHA-1 vectors as a unit test; the step
      check is one conditional `UPDATE … SET last_used_step = ? WHERE user_id = ? AND (last_used_step IS NULL OR
      last_used_step < ?)` (derived)
- [ ] Secret: 160 bits from `SecureRandom`, stored AES-256-GCM encrypted (random 12-byte IV prefixed) with
      `TOTP_ENCRYPTION_KEY` (Base64, 32 bytes); missing key outside the `local` profile stops the start; with `local` and no
      variable, a key is generated into `backend/.local/totp.key` (plan decision 15) (derived)
- [ ] `otpauth://totp/EdgeFromZero:<handle>?secret=…&issuer=EdgeFromZero&algorithm=SHA1&digits=6&period=30`; no QR code
      (A2) (derived)
- [ ] Setup replaces an unconfirmed factor; confirm sets `confirmed_at`, creates 10 recovery codes (`xxxxx-xxxxx`, Base32,
      BCrypt hashes, old ones deleted) and sets the current session's `mfa_passed = true`, so the next refresh gives
      `mfa: true`; audit `user.totp-enabled` (derived)
- [ ] Login branch (completes IDN-03, gap 13): an account with a confirmed factor gets `{mfaRequired: true, mfaTicket}`
      (an `MFA_TICKET` one-time token, 5 min) instead of a session; `login/totp` checks the code or an unused recovery code
      (marked used), consumes the ticket, starts the session with `mfa_passed = true` (derived)
- [ ] Limits: 5 code attempts per ticket (`totp:ticket:<hash>`) and 10 per account per 15 min (`totp:acct:<id>`), counted
      before the check, also for confirm and disable (derived, ADR 0008 point 5)
- [ ] Disable: a valid code or recovery code; an account holding a staff role → `409 TOTP_REQUIRED_FOR_STAFF`; deletes the
      factor and the codes; audit `user.totp-disabled` (derived)
- [ ] Staff gate: the `MfaRequiredFilter` and `PermissionsFor` of IDN-10 apply; tests: a staff `mfa: false` token reaches
      `/api/v1/me/totp/setup` and gets `403 MFA_REQUIRED` on an admin endpoint (derived)
- [ ] ARCHITECTURE §7.1: add the MFA ticket (5 min) (derived, gap 3); `TOTP_ENCRYPTION_KEY` in LOCAL_DEVELOPMENT.md and
      `.env.example` (derived)
- [ ] Tests: RFC vectors, ±1 step, step reuse refused, encryption round trip; each endpoint's success, validation,
      invalid code, conflict, limit; login with ticket: code, recovery code (once only), expired ticket, sixth attempt on a
      ticket → `429`

## 4. Data and events

Migration `V202612070310__identity_totp.sql` (DATABASE §4): `totp_factors` (`user_id` pk fk, `secret_encrypted BYTEA`,
`confirmed_at`, `last_used_step BIGINT`, `created_at`); `recovery_codes` (`user_id`, `code_hash`) pk, `used_at`, fk.
DATABASE §1 overview lists `recovery_codes` (gap 7). Events: `identity.audit.recorded` (`user.totp-enabled`,
`user.totp-disabled`).

## 5. Security

The secret is shown once at setup and never returned again; recovery codes are shown once. `toString()` of records holding
a secret, a code or a ticket hides it. Codes, secrets and tickets never logged.

## 6. Frontend

`account` chunk: `/account/totp-setup` (`TotpSetupPage`): Base32 secret (grouped by 4, copy button), the `otpauth://` link
as "Open in authenticator app", code input, then the recovery codes with "Copy" and "Download as text" and a checkbox "I
saved them". Security page section "Two-factor authentication" (status, disable with a code). A staff account with
`mfa: false` is redirected here from any route and on `MFA_REQUIRED`. `auth` chunk: `/login/totp` (`LoginTotpPage`): code
or "Use a recovery code"; the ticket is kept in memory only.

## 7. Result

