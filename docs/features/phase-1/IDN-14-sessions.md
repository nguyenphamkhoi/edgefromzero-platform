# IDN-14 — Sessions

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Planned |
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

- [ ] `GET /api/v1/me/sessions` (device, IP, last used, current), `DELETE /api/v1/me/sessions/{id}`
- [ ] Live = `revoked_at IS NULL` and a refresh token of the session not expired; at most 100 rows (no paging needed:
      sessions die after 30 days unused) (derived)
- [ ] `device`: a label from the stored user agent by a small parser in the domain (browser family: Chrome, Edge, Firefox,
      Safari, Opera; OS: Windows, macOS, iOS, Android, Linux), "Unknown device" otherwise (plan decision 28) (derived)
- [ ] `current` = the session id equals the token's `sid` (derived)
- [ ] Revoking the current session is allowed and behaves as logout (the response also clears the cookie) (derived)
- [ ] Data-level check: the session must belong to `sub`, else `404` (derived, CODING_RULES → Security)
- [ ] Revoking one session is audited: `session.revoked` (derived)
- [ ] Tests: list with two sessions (current flag, device label), parser unit tests per family, revoke own (a refresh with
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

