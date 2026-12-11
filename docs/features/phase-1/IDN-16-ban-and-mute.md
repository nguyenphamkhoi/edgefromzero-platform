# IDN-16 — Ban and mute

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Done |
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

- [x] Administrators ban (until a date or forever, with a reason): login refused, sessions revoked, `identity.user.banned`;
      Moderators mute (until a date): the forum refuses new posts (Phase 2 enforces); both audited and shown on the profile
      to staff only
- [x] Active sanction = `lifted_at IS NULL AND (until IS NULL OR until > now)`; it is the only source of the ban state,
      `users.status` has no `BANNED` (plan decision 18): an expired ban needs no job (derived)
- [x] Reason 3–500 characters, plain text; `until` in the future; a mute requires `until` (≤ 1 year) (derived)
- [x] Ban: one transaction inserts the sanction, revokes every session of the account, publishes `identity.user.banned`
      `{userId, until}` and audit `user.banned` (`after {until, reason}`); the existing access tokens die within 15 min
      (derived)
- [x] Login (IDN-03), OAuth (IDN-08) and refresh (IDN-04) refuse an actively banned account exactly like a wrong
      password / an invalid refresh token; the tests of those cases are added here (derived)
- [x] Mute: inserts the sanction, `identity.user.changed` `{changed: ["mute"]}`, audit `user.muted`; the forum reads the
      mute through identity's facade in Phase 2 (`MemberDirectory`, not built now, plan §1) (derived)
- [x] `/api/v1/public/**` reads an optional bearer token (a valid one sets the authentication, none stays anonymous), so the
      public profile can add the staff fields (derived)
- [x] Lift (unban/unmute): sets `lifted_at`; `identity.user.changed` `{changed: ["ban"|"mute"]}`, audit `user.unbanned` /
      `user.unmuted` (derived)
- [x] Protected targets (plan decision 35): yourself; an account holding ADMIN cannot be banned; a Moderator cannot mute
      an account holding a staff role → `409 SANCTION_TARGET_PROTECTED` (derived)
- [x] Concurrency: `sanctions_active_uq` (partial unique on `user_id`, `kind` where `lifted_at IS NULL`) translated to
      `ALREADY_BANNED` / `ALREADY_MUTED`; an expired, unlifted sanction is lifted in the same transaction before a new one
      (derived)
- [x] Tests: each endpoint's success, validation, forbidden (MODERATOR banning, MEMBER muting), not found, conflict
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


Slices A (identity) and C (staff-only badge) done.

- Migration `V202612101500__identity_sanctions.sql` (`sanctions` with the standard columns, `lifted_by`, `sanctions_active_uq`,
  `sanctions_user_idx`, checks for the kind, a mute's end and the lift pair); DATABASE §4 updated.
- Package `identity.sanction`: domain `SanctionKind`, `SanctionTerms` (reason 3-500 characters of plain text, end in the
  future, a mute needs an end at most one year away, `isActive`); application `ManageSanctions` (`ban`, `unban`, `mute`,
  `unmute`, each `@PreAuthorize` by `USER_BAN` / `USER_MUTE`, one transaction with the row, the event and the audit
  entry; a ban also revokes every session through `RefreshTokenStore.revokeAllSessions`), `ViewSanctions`
  (`SANCTION_VIEW`), `ActiveBans` (the one question login and refresh ask), `SanctionStore` and `JdbcSanctionStore`
  (also the `ActiveBans` bean), `SanctionErrorCode` (`ALREADY_BANNED`, `ALREADY_MUTED`, `SANCTION_TARGET_PROTECTED`, all 409).
  Api: `SanctionController` (`POST` and `DELETE` on `/api/v1/admin/users/{id}/ban` and `/mute`).
- `Login` refuses an actively banned account after its one BCrypt check with the same `INVALID_CREDENTIALS` (the attempt
  stays counted); `RefreshSession` returns `Invalid` for one. `PublicMemberController` adds `sanctions` (absent from the
  JSON otherwise) when the token holds `SANCTION_VIEW`; the optional bearer token on `/api/v1/public/**` already works
  with the resource-server chain (a valid token authenticates, none stays anonymous), so `SecurityConfig` is unchanged.
- Events: `identity.user.banned` v1 `{userId, until}` (ban), `identity.user.changed` `{changed: ["mute"]}` (mute) and
  `["ban"]` / `["mute"]` (lift), audit `user.banned`, `user.unbanned`, `user.muted`, `user.unmuted`; ARCHITECTURE §6.4 updated.
- Frontend: `MemberPage` shows an alert per sanction ("Banned until ...", "Banned permanently", "Muted until ...") with
  the reason and the issuer, only when the API returns `sanctions`; error messages added; `api.ts` regenerated.
- Tests: `SanctionTermsTest`, `ManageSanctionsTest`, `SanctionControllerTest` (the five cases for each endpoint, MFA, 401),
  `LoginTest` / `RefreshSessionTest` (banned refused, lifted allowed), `ProfileControllerTest` (staff-only sanctions),
  `SanctionIT` (rows, sessions revoked, outbox and audit rows, banned login and refresh refused, expired ban lets login
  through and is lifted as `system` by the next ban, two Administrators banning at once: one 200 and one 409, mute and lift,
  public profile staff-only), `MemberPage.test.tsx`.
- Deviations: (1) `issued_by` and `lifted_by` hold the account id as text (like `created_by`); the API shows the issuer's
  handle. (2) Plan decision 35 read literally: a Moderator cannot mute any account holding a staff role, an Administrator
  may mute staff other than themselves. (3) A ban or mute by an actor whose account is gone is `403`. (4) Validation runs
  before the target lookup, so an invalid body for an unknown account is `400`. (5) The ban check sits in `Login` and
  `RefreshSession` through the `ActiveBans` port, not in `SessionStarter`; OAuth (IDN-08) and the MFA-ticket step (IDN-09)
  start sessions and must call `ActiveBans.isBanned` too. The MFA-ticket step is closed: `LoginTotp` calls `ActiveBans.isBanned`
  after the code check (so nobody without the code learns of a ban) and refuses with the same `INVALID_CREDENTIALS`, the
  attempt counted and no session started (`LoginTotpTest`, `TotpIT`); OAuth (IDN-08) must still do the same. (6) No subscriber of `identity.user.banned` exists in Phase 1,
  so there is no duplicate-delivery test.
- Hand-overs for ADM-01: the ban and mute dialogs call the four endpoints above (`reason`, `until`) and map
  `ALREADY_BANNED`, `ALREADY_MUTED`, `SANCTION_TARGET_PROTECTED` (already in `errorMessages.ts`); the generated operation
  ids are `ban`, `unban`, `mute`, `unmute`; the sanction list of an account is on the public member page with `SANCTION_VIEW`.
- Verified 2026-12-10 on the work machine: `(cd backend && ./mvnw -B clean verify -Dit.requireDocker=true -Dmodule=identity)`
  green (378 unit tests, 76 integration tests); spotless check clean; frontend `format:check`, `lint`, `typecheck`,
  `test` (103) and `build` (bundle check) green.
