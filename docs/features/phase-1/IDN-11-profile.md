# IDN-11 — Profile

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ frontend) |
| Status | Done |
| Depends on | IDN-03, OPS-06 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-11 |

## 1. Goal

A member edits display name, handle, bio, website, time zone and avatar; anyone sees the public profile by handle.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/me` | authenticated | — | `200 {id, email, emailVerified, handle, displayName, bio, websiteUrl, timeZone, avatarUrl, roles, trustLevel, status, handleChangeableAt, createdAt}` | `401` |
| PATCH | `/api/v1/me` | authenticated | any of `{displayName, handle, bio, websiteUrl, timeZone}` | `200` (as GET) | `400 VALIDATION_FAILED`, `400 HANDLE_INVALID`, `400 HANDLE_RESERVED`, `409 HANDLE_TAKEN`, `409 HANDLE_CHANGE_TOO_SOON` |
| PUT | `/api/v1/me/avatar` | authenticated | multipart `file` | `200 {avatarUrl}` | `400 IMAGE_INVALID`, `413 IMAGE_TOO_LARGE`, `409 QUOTA_EXCEEDED` |
| DELETE | `/api/v1/me/avatar` | authenticated | — | `204` | — |
| GET | `/api/v1/public/members/{handle}` | public | — | `200 {handle, displayName, avatarUrl, bio, websiteUrl, joinedAt, trustLevel, roles}` | `404 NOT_FOUND` (unknown, `DELETED`) |

## 3. Rules and acceptance criteria

- [x] `GET/PATCH /api/v1/me`: display name, handle (changeable once per 30 days), bio (300 characters, plain text), website
      link, time zone (IANA), avatar (OPS-06, 256×256 crop); public profile `GET /api/v1/public/members/{handle}` shows
      name, avatar, bio, join date, trust level, roles
- [x] Handle rules of IDN-01; a change sets `handle_changed_at`; another change before +30 days →
      `409 HANDLE_CHANGE_TOO_SOON`; the old handle is free at once, no redirect (derived)
- [x] Bio: plain text ≤ 300 characters, trimmed, control characters except newline removed; website: `http`/`https` URL ≤
      200 characters; time zone: `ZoneId.of` of an IANA region id (no raw offsets), default `UTC` (derived)
- [x] Avatar: `ImageProcessor` (OPS-06), centre square crop scaled to 256×256 with the JDK (plan decision 27), stored
      public under `identity/avatars/<yyyy>/<uuid>.<ext>`, the old file deleted after commit; quota for identity uploads
      5 MB per account (avatars only) (derived)
- [x] `avatarUrl` = `/media/<key>` or null (derived)
- [x] Every change publishes `identity.user.changed` with the changed field names (`displayName`, `handle`, `avatar`,
      `bio`, …) (derived)
- [x] Public profile: roles shown are the staff roles plus MEMBER; a `DELETED` account → `404`; staff-only sanction fields
      are IDN-16's (derived)
- [x] Tests: GET; PATCH each field, validation, taken handle, handle change too soon (clock), reserved handle; avatar
      success (256×256, no EXIF), wrong type, too large; public profile found / unknown / deleted; another member cannot
      change this profile (there is no id in the path: only `sub`)

## 4. Data and events

No migration (columns exist from IDN-01: `bio`, `website_url`, `avatar_key`, `time_zone`, `handle_changed_at`). Event
`identity.user.changed` v1 `{userId, changed: [...]}`.

## 5. Security

Bio and display name are rendered as plain text everywhere. The public profile never shows email, status, sessions or
sanctions.

## 6. Frontend

`account` chunk: `/account/profile` (`ProfilePage`): form for the fields (time zone as a searchable select of
`Intl.supportedValuesOf('timeZone')`), avatar upload with preview, "Handle can be changed again on <date>". `public`
chunk: `/members/:handle` (`MemberPage`): avatar, name, handle, bio as text, website link (`rel="nofollow noopener"`),
joined date, trust level, role tags. Account menu link "Profile".

## 7. Result

Slices A (backend) and C (frontend) done.

- Backend `identity.profile.{api,application,domain,infrastructure}`: `ProfileController` (`GET/PATCH /api/v1/me`,
  `PUT/DELETE /api/v1/me/avatar`), `PublicMemberController` (`GET /api/v1/public/members/{handle}`), `ManageProfile`
  (one transaction per call: row lock, change, `identity.user.changed` v1 `{userId, changed}` with only the names that
  changed), `PublicProfiles`, `ProfileStore` + `JdbcProfileStore`, domain `Bio`, `WebsiteUrl`, `TimeZoneId`. The account
  is always the token's subject (no id in any path), so another member's profile cannot be reached. No migration.
- Avatar: `ImageProcessor` with `cropSquare(256)`, key `public/identity/avatars/<yyyy>/<uuid>.<ext>` (module prefix
  `identity`), the old file deleted after commit (`AfterCommitDeletion`), `/media/<key>` as `avatarUrl`.
- Frontend `features/profile`: `ProfilePage` (`/account/profile`, account chunk; searchable time-zone select, avatar
  upload with preview, "Handle can be changed again on <date>"), `MemberPage` (`/members/:handle`, public chunk); menu
  links "Profile" in the account sidebar and the user dropdown; `HANDLE_CHANGE_TOO_SOON` message added.
- Tests: `ProfileValuesTest`, `ManageProfileTest` (every field, validation, taken, too soon with the clock, avatar 256x256
  and old file removal, wrong type, too large, public found/unknown/deleted), `ProfileControllerTest` (real chain and
  tokens: 200, 400, 401, 404, 409), `ProfileIT` (rows, event, unique handle, avatar file; skipped without Docker);
  frontend `schemas.test.ts`, `MemberPage.test.tsx`, `ProfilePage.test.tsx`.
- Deviations: (1) `HANDLE_CHANGE_TOO_SOON` is in `ProfileErrorCode` (identity.profile), not `IdentityErrorCode`, to
  keep clear of IDN-04's edits. (2) The 5 MB avatar quota is checked as `QuotaGuard.check(0, size, 5 MB)`: avatars are
  the only identity upload and the old one is replaced, so the bytes in use are nil. (3) PATCH: an absent field is left
  as it is, a blank `bio` or `websiteUrl` clears it; `handleChangeableAt` is null until the handle was changed once.
  (4) A change that sets a field to its current value writes no event. (5) No audit entry (the spec asks for none).
  (6) The generated types mark every field optional, so `features/profile/types.ts` narrows them.
  (7) The avatar file is written inside the transaction; if the commit itself fails the file stays as an orphan (the
  insert failing before commit deletes it).
- Not run here (no Docker): `ProfileIT`. `sh scripts/gen-api.sh` regenerated `frontend/src/shared/types/api.ts`.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
- Review fix: the website link on a member page has `rel="nofollow ugc noopener noreferrer"` (`MemberPage.test.tsx`).