# 0008. Two-factor authentication for staff with TOTP, written on the JDK

- Status: Accepted
- Date: 2026-12-06
- Feature: IDN-09

## Context

Staff accounts (Author, Moderator, Administrator) can publish to everybody and see reports; a stolen password must not be
enough. TOTP (RFC 6238) works with any authenticator app and needs no outside service. Common Java TOTP libraries and QR-code
generators are outside the stack.

## Decision

1. TOTP with HMAC-SHA1, 6 digits, 30-second steps, ±1 step accepted, each step usable once per account (the last used
   step is stored). Written with `javax.crypto.Mac`; tested against the RFC 6238 test vectors.
2. The 160-bit secret is generated with `SecureRandom` and stored encrypted (AES-GCM, key `TOTP_ENCRYPTION_KEY`, a
   server secret). Ten single-use recovery codes, stored as BCrypt hashes.
3. Setup shows the secret in Base32 and an `otpauth://` link (which opens the authenticator app on a phone); **no QR
   code** until a QR library is approved (WAITING_ON_USER). Setup completes only after one valid code.
4. Every staff role requires TOTP. A staff account without it gets tokens with `mfa: false`, which reach only
   `/api/v1/me/**` and the setup endpoints; staff permissions need `mfa: true`. Members may turn TOTP on too.
5. Login with a password or OAuth returns an MFA ticket (5 minutes, single use) when TOTP is on;
   `POST /api/v1/auth/login/totp` exchanges it with a code or a recovery code. The TOTP attempt limit is 5 per ticket and
   10 per account per 15 minutes.

## Consequences

- No library, no outside service; any authenticator app works.
- Setting up on a desktop means typing the secret or opening the link on the phone; a QR code is a small approved library
  away.
- Losing the phone and the recovery codes needs an Administrator to reset TOTP (audited); for the only Administrator,
  the reset is a documented SQL step in DEPLOYMENT.md.
