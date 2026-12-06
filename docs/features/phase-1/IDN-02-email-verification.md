# IDN-02 — Email verification

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Planned |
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

- [ ] Single-use link valid 24 h; status → `ACTIVE`; resend always `202`, at most 3/hour/account; an unverified account can
      log in but cannot post or open the journal
- [ ] The token is consumed by one conditional `UPDATE … SET used_at = now() WHERE token_hash = ? AND purpose =
      'VERIFY_EMAIL' AND used_at IS NULL AND expires_at > now()`; zero rows → `400 TOKEN_INVALID` (unknown, used, expired
      alike) (derived, ADR 0006)
- [ ] Verified: `email_verified_at` set, status `PENDING_VERIFICATION` → `ACTIVE` (an aggregate method; other statuses
      unchanged); publishes `identity.user.changed` `{changed: ["status"]}` (derived)
- [ ] Resend: unknown email, already verified, or over the limit (`resend:acct:<id>` counter, 3/hour, counted before) →
      still `202` with nothing sent; otherwise earlier unused `VERIFY_EMAIL` tokens of the account are expired and a new one
      issued (`identity.user.verification-requested`, as IDN-01) (derived)
- [ ] Resend spends one BCrypt check when the email is unknown, so the time does not reveal it (derived, CODING_RULES)
- [ ] "Can log in but cannot post or open the journal": the token of an unverified account lacks `FORUM_PARTICIPATE` and
      `JOURNAL_USE` (IDN-10 map); asserted in IDN-03's login test (derived, plan decision 16)
- [ ] Endpoint tests: verify success, validation, used token, expired token (clock), resend for unknown/verified/over-limit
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

