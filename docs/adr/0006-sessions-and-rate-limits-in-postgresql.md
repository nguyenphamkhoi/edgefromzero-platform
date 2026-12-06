# 0006. Sessions, single-use tokens and attempt limits in PostgreSQL; request limits in memory

- Status: Accepted
- Date: 2026-12-06
- Feature: IDN-03, IDN-04, IDN-05, OPS-05

## Context

EduMng keeps refresh-token families, single-use tokens and attempt counters in Redis with Lua scripts (its ADR 0011). Redis
is dropped (ADR 0003). The same guarantees are needed: of two concurrent refreshes with one token exactly one wins; two tabs
refreshing together are not treated as theft; parallel login guesses cannot pass the limit.

## Decision

1. **Sessions.** `identity.refresh_tokens` (token hash, family id, user, issued, expires, used at, replaced by) and
   `identity.sessions` (the family: user, created, last used, user agent, IP, revoked at). A refresh selects the token row
   `FOR UPDATE`; a live token is marked used and a new one is inserted in the same transaction. A used token within 10
   seconds of its use is a race: `401 REFRESH_TOKEN_INVALID`, nothing revoked, no `Set-Cookie`. Later: the family is
   revoked, `401 TOKEN_REUSED`, the cookie cleared, an audit event. 30 days sliding, no absolute maximum.
2. **Single-use tokens.** `identity.one_time_tokens` (purpose, hash, user, expires, used at); consumed with
   `UPDATE … SET used_at = now() WHERE hash = ? AND used_at IS NULL AND expires_at > now()` (one row or none).
3. **Attempt limits** (security-relevant, must survive a restart): `identity.attempt_counters (key, window_start, count)`,
   counted **before** the check with one `INSERT … ON CONFLICT DO UPDATE SET count = count + 1 RETURNING count`, the window
   reset in the same statement. Over the limit: `429` with `Retry-After`.
4. **Request rate limits** (abuse protection, may reset on restart): a token bucket per IP and per account in memory
   (`common.ratelimit`, a `ConcurrentHashMap` with expiring entries), 20 requests/s, burst 40; stricter buckets for writes
   of new members (ADR 0012).
5. An hourly job deletes expired rows.

## Consequences

- Correct on one instance and on several (row locks, single statements); the in-memory buckets would become per-instance
  with a second instance, which the rest of the design does not plan for (ADR 0003).
- A few more writes per refresh than Redis needed; negligible at this size.
- The session list of IDN-14 (revoke one device) is a query over `identity.sessions`.
