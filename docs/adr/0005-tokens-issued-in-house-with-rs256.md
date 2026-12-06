# 0005. Access tokens are JWT RS256 issued in-house; signing keys are mounted PEM files

- Status: Accepted
- Date: 2026-12-06
- Feature: IDN-17 (used by IDN-03, IDN-04)

## Context

The SPA needs a short-lived access token and a long-lived session. EduMng's identity service issues its own tokens (its
ADR 0006) instead of running an authorization server, and the owner knows that code.

| Option | Why not chosen |
|---|---|
| Spring Authorization Server | A new library with its own tables, built for OAuth flows the platform does not offer to third parties |
| Server-side HTTP sessions only | Works for one instance, but every API call would need the session store, and the mobile-friendly bearer flow EduMng uses would be lost |
| HS256 with a shared secret | Any verifier could also sign; RS256 keeps the private key in one place and publishes a JWKS |

## Decision

identity signs tokens with `NimbusJwtEncoder` (spring-security-oauth2-jose): header `alg: RS256`, `kid`; claims `sub`,
`sid` (session = refresh-token family), `roles`, `perms`, `mfa`, `iss` (`APP_PUBLIC_URL`), `aud` (`platform`), `iat`,
`exp` (15 minutes), `jti`. Private keys are PKCS#8 PEM files in `JWT_SIGNING_KEYS_DIR`, one per `kid`; the active one is
`JWT_ACTIVE_KID`. Rotation: put a new file, change `JWT_ACTIVE_KID`, restart; the previous key stays published as
`RETIRING` until its last token expired, then a job retires it. The app validates tokens in-process with a `JwtDecoder` over
the same public keys; `/.well-known/jwks.json` publishes them for outside clients. Locally, a development key is generated
on first start into an ignored folder; in production the key file is created once on the VPS (DEPLOYMENT.md) and never
leaves it except in the encrypted backup.

## Consequences

- No new library; issuing is visible code, tested with keys generated into a temporary directory.
- An access token stays valid up to 15 minutes after a ban or a logout; refresh is where revocation bites.
- The key file is a secret of the server, listed in the backup and restore steps.
