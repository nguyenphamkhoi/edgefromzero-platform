# IDN-16 — Ban and mute

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Planned |
| Depends on | IDN-04, IDN-10, IDN-11 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-16 |

## 1. Goal

An Administrator bans an account (it can no longer log in) and a Moderator mutes one (the forum will refuse its new
posts); both are audited and visible to staff on the profile.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/admin/users/{id}/ban` | `USER_BAN` (`mfa: true`) | `{reason, until?}` | `200 {sanction}` | `400 VALIDATION_FAILED`, `403`, `404`, `409 ALREADY_BANNED`, `409 SANCTION_TARGET_PROTECTED` |
| DELETE | `/api/v1/admin/users/{id}/ban` | `USER_BAN` | — | `204` | `403`, `404` (also: no active ban) |
| POST | `/api/v1/admin/users/{id}/mute` | `USER_MUTE` (`mfa: true`) | `{reason, until}` | `200 {sanction}` | `400`, `403`, `404`, `409 ALREADY_MUTED`, `409 SANCTION_TARGET_PROTECTED` |
| DELETE | `/api/v1/admin/users/{id}/mute` | `USER_MUTE` | — | `204` | `403`, `404` |
| GET | `/api/v1/public/members/{handle}` | public; with `SANCTION_VIEW` | — | adds `sanctions: [{kind, until, reason, issuedBy, issuedAt}]` for staff only | — |

`sanction` = `{id, kind, reason, until, issuedBy, issuedAt}`.

## 3. Rules and acceptance criteria

- [ ] Administrators ban (until a date or forever, with a reason): login refused, sessions revoked, `identity.user.banned`;
      Moderators mute (until a date): the forum refuses new posts (Phase 2 enforces); both audited and shown on the profile
      to staff only
- [ ] Active sanction = `lifted_at IS NULL AND (until IS NULL OR until > now)`; it is the only source of the ban state,
      `users.status` has no `BANNED` (plan decision 18): an expired ban needs no job (derived)
- [ ] Reason 3–500 characters, plain text; `until` in the future; a mute requires `until` (≤ 1 year) (derived)
- [ ] Ban: one transaction inserts the sanction, revokes every session of the account, publishes `identity.user.banned`
      `{userId, until}` and audit `user.banned` (`after {until, reason}`); the existing access tokens die within 15 min
      (derived)
- [ ] Login (IDN-03), OAuth (IDN-08) and refresh (IDN-04) refuse an actively banned account exactly like a wrong
      password / an invalid refresh token; the tests of those cases are added here (derived)
- [ ] Mute: inserts the sanction, `identity.user.changed` `{changed: ["mute"]}`, audit `user.muted`; the forum reads the
      mute through identity's facade in Phase 2 (`MemberDirectory`, not built now, plan §1) (derived)
- [ ] `/api/v1/public/**` reads an optional bearer token (a valid one sets the authentication, none stays anonymous), so the
      public profile can add the staff fields (derived)
- [ ] Lift (unban/unmute): sets `lifted_at`; `identity.user.changed` `{changed: ["ban"|"mute"]}`, audit `user.unbanned` /
      `user.unmuted` (derived)
- [ ] Protected targets (plan decision 35): yourself; an account holding ADMIN cannot be banned; a Moderator cannot mute
      an account holding a staff role → `409 SANCTION_TARGET_PROTECTED` (derived)
- [ ] Concurrency: `sanctions_active_uq` (partial unique on `user_id`, `kind` where `lifted_at IS NULL`) translated to
      `ALREADY_BANNED` / `ALREADY_MUTED`; an expired, unlifted sanction is lifted in the same transaction before a new one
      (derived)
- [ ] Tests: each endpoint's success, validation, forbidden (MODERATOR banning, MEMBER muting), not found, conflict
      (already, protected); banned login/refresh/OAuth refused; an expired ban lets the login through (clock); the profile
      shows sanctions with `SANCTION_VIEW` only

## 4. Data and events

Migration `V202612070400__identity_sanctions.sql` (DATABASE §4): `sanctions` (S): `user_id` fk, `kind` check `BAN`/`MUTE`,
`reason VARCHAR(500)`, `until`, `lifted_at`, `lifted_by VARCHAR(64)`, `issued_by VARCHAR(64)`; `sanctions_active_uq`;
`sanctions_user_idx`. DATABASE §4: `users.status` without `BANNED`, `lifted_by` added. Events: `identity.user.banned` v1
`{userId, until}` (subscribers forum and notification come in Phase 2), `identity.user.changed`, `identity.audit.recorded`.

## 5. Security

Permission checks on the application methods; data-level: the target must exist and be live. Reasons are shown to staff
only, never on the public answer for guests or members.

## 6. Frontend

`public` chunk: `MemberPage` (IDN-11) shows a "Banned until …" / "Muted until …" badge and the reason only when the API
returns `sanctions` (staff). The ban and mute dialogs are ADM-01's.

## 7. Result

