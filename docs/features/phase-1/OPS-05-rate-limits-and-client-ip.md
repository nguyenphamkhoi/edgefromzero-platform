# OPS-05 — Request rate limits and client IP

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | common |
| Status | Done |
| Depends on | OPS-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-05 |

## 1. Goal

Every request is counted against a per-IP and a per-account budget in memory, and every module reads the client IP from
one resolver that cannot be spoofed with a header.

## 2. API

Any endpoint: over the budget → `429 RATE_LIMITED`, `Retry-After: <seconds>`, `ProblemDetail`.

Java API in `com.edgefromzero.common.web`: `ClientIp.of(HttpServletRequest)` (or a request-scoped `ClientIpResolver`
bean) returning the address as text.

## 3. Rules and acceptance criteria

- [x] In-memory token buckets per IP and per account (20/s, burst 40) with `429` + `Retry-After`; the client IP from
      `CF-Connecting-IP` only when `TRUSTED_PROXY_HEADER` is set; tests for the limit and the header spoofing case
- [x] `TRUSTED_PROXY_HEADER` names the header (`CF-Connecting-IP` in production); unset → the socket's remote address,
      whatever headers arrive; a header value that is not an IPv4/IPv6 literal is ignored (derived)
- [x] The filter runs after authentication: the account bucket keys on the token's `sub`; anonymous requests use the IP
      bucket only; `/livez` and `/readyz` are not counted (derived)
- [x] Buckets in a `ConcurrentHashMap` with expiry of entries idle for 10 minutes (no library); rate and burst from
      `platform.ratelimit.per-second` / `burst` (tests set small values) (derived, ADR 0006 point 4)
- [x] A multi-thread test: 100 parallel requests from one IP with burst 40 → exactly 40 pass at time zero (`Clock`
      injected) (derived, CODING_RULES → concurrency)
- [x] `LOCAL_DEVELOPMENT.md` and (when it exists) `deploy/prod/.env.example` list `TRUSTED_PROXY_HEADER` (derived)

## 4. Data and events

—

## 5. Security

The IP is personal data: never logged. The resolver is the only place that reads proxy headers; identity's attempt
counters (ADR 0006) and the audit IP use it.

## 6. Frontend

The axios client shows the `RATE_LIMITED` message (already mapped in OPS-03's error-message file; add the code if missing).

## 7. Result

Built in `com.edgefromzero.common.web`: `ClientIpResolver` (bean; `platform.proxy.trusted-header` from
`TRUSTED_PROXY_HEADER`), `RequestRateLimiter` (token buckets in a `ConcurrentHashMap`, idle entries swept after 10 minutes
while requests arrive, no scheduled job), `RateLimitFilter` (`429 RATE_LIMITED` + `Retry-After`; new `CommonErrorCode`),
`RateLimitConfig` (`platform.ratelimit.per-second` / `burst`, env `PLATFORM_RATELIMIT_PER_SECOND` / `_BURST`; the filter's
servlet registration is disabled). `SecurityConfig` adds the filter after `AnonymousAuthenticationFilter`, so any token
filter the identity module adds earlier in the chain has already run; the account bucket keys on
`Authentication.getName()` (the token's `sub` once identity maps it).

- Tests: `ClientIpResolverTest`, `RequestRateLimiterTest` (100 threads, burst 40 → exactly 40 pass) and
  `RateLimitFilterTest` ran green; `RateLimitIT` is written but skipped (no Docker): run
  `cd backend && ./mvnw clean verify -Dmodule=app` on the work machine.
- `docs/LOCAL_DEVELOPMENT.md` lists the three variables. For `deploy/prod/.env.example` (OPS-08): `TRUSTED_PROXY_HEADER`
  (`CF-Connecting-IP` in production, unset locally), `PLATFORM_RATELIMIT_PER_SECOND` (default 20) and
  `PLATFORM_RATELIMIT_BURST` (default 40).
- Frontend: the `RATE_LIMITED` message is in `frontend/src/shared/api/errorMessages.ts`.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
