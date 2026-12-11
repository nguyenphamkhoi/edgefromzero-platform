# IDN-14 — Sessions

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Done |
| Depends on | IDN-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-14 |

## 1. Goal

A member sees the devices where the account is signed in and ends any one of them.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/me/sessions` | authenticated | — | `200 [{id, device, ip, createdAt, lastUsedAt, current}]` (live sessions, most recent first) | `401 UNAUTHENTICATED` |
| DELETE | `/api/v1/me/sessions/{id}` | authenticated | — | `204` | `401 UNAUTHENTICATED`, `404 NOT_FOUND` (unknown, revoked, or another member's) |

## 3. Rules and acceptance criteria

- [x] `GET /api/v1/me/sessions` (device, IP, last used, current), `DELETE /api/v1/me/sessions/{id}`
- [x] Live = `revoked_at IS NULL` and a refresh token of the session not expired; at most 100 rows (no paging needed:
      sessions die after 30 days unused) (derived)
- [x] `device`: a label from the stored user agent by a small parser in the domain (browser family: Chrome, Edge, Firefox,
      Safari, Opera; OS: Windows, macOS, iOS, Android, Linux), "Unknown device" otherwise (plan decision 28) (derived)
- [x] `current` = the session id equals the token's `sid` (derived)
- [x] Revoking the current session is allowed and behaves as logout (the response also clears the cookie) (derived)
- [x] Data-level check: the session must belong to `sub`, else `404` (derived, CODING_RULES → Security)
- [x] Revoking one session is audited: `session.revoked` (derived)
- [x] Tests: list with two sessions (current flag, device label), parser unit tests per family, revoke own (a refresh with
      it then fails), revoke another member's session → `404`, unknown id → `404`, unauthenticated

## 4. Data and events

No migration (`identity.sessions`, IDN-03). Event `identity.audit.recorded` (`session.revoked`).

## 5. Security

The IP and user agent are the member's own data, shown only to them (and to Administrators in ADM-01). Another member's
session answers `404`.

## 6. Frontend

`account` chunk: "Where you're signed in" section of `/account/security`: a list (device, IP, last used in the member's
time zone, "This device" tag), "End session" per row with a confirmation, next to IDN-05's "Log out everywhere".

## 7. Result

Built on `feat/IDN-14-sessions`. No migration, no new event type, no new setting.

- `GET /api/v1/me/sessions` and `DELETE /api/v1/me/sessions/{id}` added to `MySessionsController`; `ManageSessions`
  (application) with the port `MySessionStore` and `JdbcMySessionStore`; `DeviceLabel` (domain) is the user-agent parser.
- Live = `revoked_at IS NULL` and `EXISTS` a refresh token with `expires_at` after the application clock; ordered by
  `last_used_at` then `created_at`, newest first, `LIMIT 100`. The revoke is one `UPDATE ... WHERE id AND user_id AND
  revoked_at IS NULL RETURNING user_agent`: unknown, revoked and another member's session are the same `404 NOT_FOUND`.
- `current` compares the path or row id with the token's `sid`; revoking the current session also sends the cleared
  `efz_refresh` cookie (the cookie itself is scoped to `/api/v1/auth`, so the server decides by `sid`, not by the cookie).
- Audit: `session.revoked` (actor = the member, target `session`/id, `after {device}`) through `AuditRecorder`, in the
  business transaction; ARCHITECTURE §6.4 and DATABASE.md updated.
- Frontend: `SessionsList` on `/account/security` ("Where you're signed in", "This device" tag, last use in the profile's
  time zone, "End session" with a confirmation; ending the current session logs out and goes home).
- Tests: `DeviceLabelTest` (per family), `ManageSessionsTest`, `MySessionsControllerTest` (web slice), `MySessionsIT`
  (list with live, revoked and expired sessions, revoke own and then refresh is refused, another member's `404`, unknown
  and twice `404`, bad id `400`, `401`, audit outbox row), `SessionsList.test.tsx`; `TestTokens.ofSession` added.
  Delivering `identity.audit.recorded` twice is covered by `AuditLogIT` (the shared audit subscriber).
- Deviations: a device with a known system but unknown browser is labelled "Unknown browser on <OS>", a known browser with
  an unknown system just the browser (the spec only fixes "Unknown device" for the rest). The profile's time zone comes
  from `GET /api/v1/me` (UTC while it loads). The controller methods are named `listMySessions` and `revokeMySession` so
  the generated OpenAPI `operationId`s do not collide with other controllers' `list` and `revoke`.
- Hand-over for ADM-01: an Administrator's view of another member's sessions needs its own admin endpoint (this one is
  always the token's subject); `ManageSessions.revoke` and `MySessionStore` can be reused with an admin permission.

