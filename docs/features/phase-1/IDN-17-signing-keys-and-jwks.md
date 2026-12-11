# IDN-17 — Signing keys and JWKS

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity |
| Status | Done |
| Depends on | OPS-01, OPS-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-17 |

## 1. Goal

identity signs access tokens with an RS256 key from a mounted PEM file, the app validates them in-process, and outside
clients read the public keys at `/.well-known/jwks.json`.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/.well-known/jwks.json` | public | — | `200` JWK set (`kty`, `kid`, `use: sig`, `alg: RS256`, `n`, `e`) of `ACTIVE` and `RETIRING` keys; `Cache-Control: public, max-age=300` | — |

Java API: `AccessTokenIssuer.issue(AccessTokenClaims)` → signed JWT (used by IDN-03, IDN-04, IDN-09); the
`JwtDecoder` bean used by Spring Security's resource server.

## 3. Rules and acceptance criteria

- [x] ADR 0005: active and retiring keys published at `/.well-known/jwks.json`; rotation by configuration and restart; the
      retire job; a missing key file stops the start
- [x] Claims `sub`, `sid`, `roles`, `perms`, `mfa`, `iss` (`APP_PUBLIC_URL`), `aud` (`platform`), `iat`, `exp` (15 min,
      `platform.identity.access-token-ttl`), `jti`; header `kid`; `NimbusJwtEncoder` (derived, ADR 0005)
- [x] Keys: `JWT_SIGNING_KEYS_DIR/<kid>.pem` (PKCS#8 RSA 2048+); `JWT_ACTIVE_KID` names the active one. At start: the
      active key file must exist and parse (else the start fails with a clear message, no key material logged); a new kid
      is inserted `ACTIVE`, the previous `ACTIVE` row becomes `RETIRING` with `retire_after = now + access-token TTL`
      (derived)
- [x] The decoder accepts tokens signed by `ACTIVE` or `RETIRING` keys, checks `iss`, `aud`, `exp` (30 s clock skew)
      (derived)
- [x] Job `identity.signing-key-retire` hourly: `RETIRING` rows past `retire_after` → `RETIRED` (no longer published or
      accepted) (derived)
- [x] Development key (OPS-04 criterion, plan decision 14): with the `local` profile and no file for `JWT_ACTIVE_KID`
      (default `dev-1`), a 2048-bit key is generated into `backend/.local/keys/`; never outside `local` (derived)
- [x] `generate-signing-key <kid>` (DEPLOYMENT §7.3): a plain `main` class in identity's infrastructure
      (`GenerateSigningKey`) that writes `<dir>/<kid>.pem` with mode 600 and refuses to overwrite; OPS-07 wires it into the
      image's entrypoint (derived)
- [x] Tests: keys generated into a temporary directory; issue → decode round trip; a token of an unknown or `RETIRED` kid
      refused; rotation (two kids published); the missing-file start failure; JWKS content

## 4. Data and events

Migration `V202612070130__identity_signing_keys.sql` (DATABASE §4): `signing_keys` (`kid VARCHAR(64)` pk, `status` check
`ACTIVE`/`RETIRING`/`RETIRED`, `public_jwk JSONB`, `private_key_file VARCHAR(255)`, `activated_at`, `retire_after`);
`signing_keys_one_active_uq` partial unique on (`status`) where `status = 'ACTIVE'`. DATABASE §4 marked built for this
table. No events.

## 5. Security

The private key never enters the database, a log or a response. Key files are read-only to the app user. Variables
`JWT_SIGNING_KEYS_DIR`, `JWT_ACTIVE_KID` in LOCAL_DEVELOPMENT.md (and `.env.example`, OPS-08).

## 6. Frontend

—

## 7. Result

Built in `com.edgefromzero.identity`: `signingkey/` (domain `SigningKey`, application `SigningKeys`, `PemKeyFiles`,
`SigningKeyStartup`, `SigningKeyRetireJob`, infrastructure `JdbcSigningKeyStore`, `GenerateSigningKey`, api
`JwksController`) and `token/` (`AccessTokenIssuer`, `AccessTokenClaims`, `TokenConfig` with the `JwtEncoder`,
`JwtDecoder` and the `perms` authorities converter). Migration `V202612070130__identity_signing_keys.sql`.

- Start: `SigningKeyStartup` (after Flyway) activates `JWT_ACTIVE_KID`; the previous `ACTIVE` row becomes `RETIRING` with
  `retire_after = now + access-token TTL`. A missing or unparsable file stops the start. Generation of a missing file only
  where `platform.jwt.generate-missing-key` is true (`application-local.yml` and the test properties).
- Deviations: (1) `SecurityConfig` now wires `oauth2ResourceServer().jwt()` with problem+json 401/403 (the starter
  `spring-boot-starter-oauth2-resource-server`, ARCHITECTURE section 2); web-slice tests import the test configuration
  `common.web.WebSliceSecurityTestConfig` (rate-limit beans and a stub `JwtDecoder`) next to `SecurityConfig`.
  (2) At integration the local key folder follows the other local paths: `./.local/keys`, relative to `backend/` (no
  `workingDirectory` in `spring-boot-maven-plugin`). (3) New settings `platform.public-url`, `platform.identity.access-token-ttl`,
  `platform.identity.signing-key-retire-cron` (`-` switches the job off), `platform.jwt.active-kid`,
  `platform.jwt.generate-missing-key` in `application.yml`. (4) `deploy/prod/.env.example` does not exist yet (OPS-08):
  `JWT_SIGNING_KEYS_DIR` and `JWT_ACTIVE_KID` must be added there then.
- Production key: needs no new WAITING_ON_USER row (the VPS `.env` row already names `JWT_ACTIVE_KID` and the key file).
- Checks: `./mvnw clean verify -Dmodule=identity` green (65 unit tests); `SigningKeysIT` (6 tests, PostgreSQL) written but
  skipped here without Docker, so re-run on the work machine.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
