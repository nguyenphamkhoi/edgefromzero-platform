# IDN-09 — Two-factor (TOTP)

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Done |
| Depends on | IDN-03, IDN-10 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-09 |

## 1. Goal

A member (and every staff account, by force) turns on TOTP with any authenticator app; logging in then needs a code or a
recovery code, and staff permissions need a token that passed it.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/me/totp/setup` | authenticated (also `mfa: false` staff) | `{password?}` | `200 {secret, otpauthUrl}` | `400 CURRENT_PASSWORD_INVALID`, `403 RECENT_LOGIN_REQUIRED`, `409 TOTP_ALREADY_ENABLED`, `429 RATE_LIMITED` |
| POST | `/api/v1/me/totp/confirm` | authenticated | `{code}` | `200 {recoveryCodes: [10]}` | `400 VALIDATION_FAILED`, `400 MFA_CODE_INVALID`, `409 TOTP_NOT_PENDING`, `429 RATE_LIMITED` |
| DELETE | `/api/v1/me/totp` | authenticated | `{code}` (TOTP or recovery code) | `204` | `400 MFA_CODE_INVALID`, `409 TOTP_NOT_ENABLED`, `409 TOTP_REQUIRED_FOR_STAFF`, `429 RATE_LIMITED` |
| GET | `/api/v1/me/totp` | authenticated | — | `200 {enabled, confirmedAt, recoveryCodesLeft}` | — |
| POST | `/api/v1/auth/login/totp` | public | `{mfaTicket, code}` | `200 {accessToken, expiresIn, mfaRequired: false}` + cookie | `400 VALIDATION_FAILED`, `401 MFA_TICKET_INVALID`, `401 MFA_CODE_INVALID`, `429 RATE_LIMITED` |

## 3. Rules and acceptance criteria

- [x] ADR 0008: setup with Base32 secret and `otpauth://` link, confirmed by one code; 10 recovery codes shown once; RFC 6238
      vectors pass; a step is used once; required for staff (`mfa: false` tokens reach only `/me` and setup); disable needs
      a code
- [x] TOTP on `javax.crypto.Mac` (HmacSHA1, 6 digits, 30 s, ±1 step); the RFC 6238 SHA-1 vectors as a unit test; the step
      check is one conditional `UPDATE … SET last_used_step = ? WHERE user_id = ? AND (last_used_step IS NULL OR
      last_used_step < ?)` (derived)
- [x] Secret: 160 bits from `SecureRandom`, stored AES-256-GCM encrypted (random 12-byte IV prefixed) with
      `TOTP_ENCRYPTION_KEY` (Base64, 32 bytes); missing key outside the `local` profile stops the start; with `local` and no
      variable, a key is generated into `backend/.local/totp.key` (plan decision 15) (derived)
- [x] `otpauth://totp/EdgeFromZero:<handle>?secret=…&issuer=EdgeFromZero&algorithm=SHA1&digits=6&period=30`; no QR code
      (A2) (derived)
- [x] Setup replaces an unconfirmed factor; confirm sets `confirmed_at`, creates 10 recovery codes (`xxxxx-xxxxx`, Base32,
      BCrypt hashes, old ones deleted) and sets the current session's `mfa_passed = true`, so the next refresh gives
      `mfa: true`; audit `user.totp-enabled` (derived)
- [x] Login branch (completes IDN-03, gap 13): an account with a confirmed factor gets `{mfaRequired: true, mfaTicket}`
      (an `MFA_TICKET` one-time token, 5 min) instead of a session; `login/totp` checks the code or an unused recovery code
      (marked used), consumes the ticket, starts the session with `mfa_passed = true` (derived)
- [x] Limits: 5 code attempts per ticket (`totp:ticket:<hash>`) and 10 per account per 15 min (`totp:acct:<id>`), counted
      before the check, also for confirm and disable (derived, ADR 0008 point 5)
- [x] Disable: a valid code or recovery code; an account holding a staff role → `409 TOTP_REQUIRED_FOR_STAFF`; deletes the
      factor and the codes; audit `user.totp-disabled` (derived)
- [x] Staff gate: the `MfaRequiredFilter` and `PermissionsFor` of IDN-10 apply; tests: a staff `mfa: false` token reaches
      `/api/v1/me/totp/setup` and gets `403 MFA_REQUIRED` on an admin endpoint (derived)
- [x] ARCHITECTURE §7.1: add the MFA ticket (5 min) (derived, gap 3); `TOTP_ENCRYPTION_KEY` in LOCAL_DEVELOPMENT.md and
      `.env.example` (derived)
- [x] Tests: RFC vectors, ±1 step, step reuse refused, encryption round trip; each endpoint's success, validation,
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

Built in slices A1 (core), A2 (endpoints, login step), C (frontend), then merged with the verified phase branch. Verified on the
work machine (Docker): `./mvnw -B clean verify -Dit.requireDocker=true -Dmodule=identity` (75 tests, `TotpIT` 8 on real PostgreSQL:
RFC 6238 vectors, +-1 step, step reuse, AES-GCM round trip, key resolution, services, web slices), `-Dmodule=app` (36 + 10, the MFA
filter and `SecurityConfig`), `spotless:check`. Frontend: `format:check`, `lint`, `typecheck`, `test` (130), `build` (bundle check ok).
`sh scripts/gen-api.sh` regenerated `api.ts` after the merge.

- **Backend** (`identity/totp`): `domain` (`Totp`, `Base32`, `RecoveryCodes`), `application` (`TwoFactor` setup/confirm/disable/status,
  `LoginTotp`, `CodeChecker`, `TotpAttempts`, `TotpChanges`), `infrastructure` (`AesGcmSecretCipher`, `JdbcTotpStore`, `TotpConfig`
  with the real `MfaRequirement`, replacing `LoginConfig`), `api` (`TotpController`, `LoginTotpController`). Migration
  `V202612071910__identity_totp.sql` (the spec's `V202612070310` is below the applied versions, so a new one). Events: only
  `identity.audit.recorded` (`user.totp-enabled`, `user.totp-disabled`).
- **Endpoints**: the five of §2, plus `identity` error codes `TOTP_ALREADY_ENABLED`, `TOTP_NOT_PENDING`, `TOTP_NOT_ENABLED`,
  `TOTP_REQUIRED_FOR_STAFF`, `MFA_CODE_INVALID` (400 on `/me/totp`, 401 on `login/totp`, one code with two statuses), `MFA_TICKET_INVALID`.
- **Key**: `platform.totp.encryption-key` from `TOTP_ENCRYPTION_KEY` (already in `compose.prod.yml` and `.env.example`); `local`
  generates `backend/.local/totp.key` (`TOTP_KEY_FILE`); tests generate one under `target/`. Row W13 in `WAITING_ON_USER.md`.
- **Frontend**: `/login/totp` (`LoginTotpPage`, ticket in an in-memory store), `/account/totp-setup` (`TotpSetupPage`), `/account/security`
  (the `SecurityPage` of IDN-05 gets the two-factor section above its sessions section; IDN-14 adds its sections), `StaffMfaGate` (staff with `mfa: false` go to the setup
  from every route), `403 MFA_REQUIRED` goes to the setup (`setMfaRequiredHandler`). No QR code (ADR 0008, `WAITING_ON_USER.md` A2): secret
  in groups of four, copy button, `otpauth://` link.

### Deviations and decisions (derived)

- Limits: a valid code gives the attempt back (`release`), so only failures count, like the login; confirm and disable share
  `totp:acct:<id>`, and the account counter is incremented by every second-factor attempt (login step, confirm, disable).
- `login/totp` looks the ticket up without consuming it (new `OneTimeTokenStore.findUsable`), counts, checks the code, then consumes
  the ticket in one conditional UPDATE: a wrong code leaves the ticket usable until the 5-attempt limit; two parallel requests with
  different recovery codes on one ticket burn both codes but start one session.
- A recovery code is checked with up to ten BCrypt comparisons (cost 12, about 2.5 s worst case); the 10-per-15-minutes limit bounds it.
- Disable of a member without a confirmed factor is `409 TOTP_NOT_ENABLED` even when a setup is pending; staff are refused
  (`TOTP_REQUIRED_FOR_STAFF`) before a code is asked, so staff never spend attempts there.
- Using a recovery code writes no audit entry (the spec asks for enabled and disabled only); suggested as a follow-up.
- The setup page asks for a button press before creating a secret (a mount-time `POST` would replace the pending secret twice in React strict mode).
- After confirm the SPA calls the refresh endpoint at once, so the next token has `mfa: true` and a staff member's permissions.

### Hand-overs

- IDN-08 (OAuth): an OAuth login of an account where `MfaRequirement.requiredFor(userId)` is true issues `MfaTickets.issue(userId, now)` and
  redirects to `/login/totp` with the ticket held by the SPA (`useMfaTicketStore.set`); `LoginTotp.login` is the same exchange (a
  one-time `mfaTicket` hand-off instead of a cookie, as ARCHITECTURE §7 sequence shows).
- ADM-01 (reset TOTP): `TotpStore.delete(userId)` removes the factor and the codes; the admin action writes its own audit entry
  (`user.totp-reset`) and must also end the member's sessions' `mfa_passed` if needed. Reuse `TotpChanges`-style transaction.
- IDN-14 adds its sections to `SecurityPage`; IDN-05 and IDN-14 read `sessions.mfa_passed` unchanged.

### Review fixes

- Review fix: `setup` now proves the owner, like IDN-13's deletion: an account with a password sends it in `{password}` (IDN-07's
  `CurrentPasswordGate`, 5 wrong per 15 min, `400 CURRENT_PASSWORD_INVALID`), an account without one (OAuth only) needs a session
  younger than `platform.identity.totp-recent-login` (`PT10M`, `403 RECENT_LOGIN_REQUIRED`); new `TotpReauth`. `confirm` ends every
  other session of the member (`revokeOtherSessions`, count in the audit `after`), so a stolen token cannot keep running beside the
  new factor. `TotpSetupPage` asks for the password (empty for a provider-only account). Tests: `TwoFactorTest`, `TotpControllerTest`,
  `TotpIT`, `TotpSetupPage.test.tsx`.