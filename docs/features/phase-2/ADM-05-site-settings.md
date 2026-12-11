# ADM-05 — Site settings

| | |
|---|---|
| Phase | 2 — Community |
| Module | admin (+ identity, frontend) |
| Status | Planned |
| Depends on | P0 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, ADM-05 |

Slices: A admin · B identity · C frontend

## 1. Goal

An Administrator changes the site's name, banner, registration switch, trust-level thresholds, forum limits and quotas
without a release; every module reads them through one cached facade and every change is audited.

## 2. API

`mfa: true` on admin calls. Controller methods `readSettings`, `updateSettings`, `readPublicSite`.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/settings` | `SITE_SETTINGS` | — | `200 {settings: [{key, group, value, defaultValue, updatedAt}]}` every known key, effective value | `403` |
| PUT | `/api/v1/admin/settings` | `SITE_SETTINGS` | `{values: {<key>: <value> \| null}}` (1–60 keys; `null` resets to the default) | `200` as GET | `400 SETTING_INVALID` (unknown key, wrong type, out of range, cross-key rule; names the key), `403` |
| GET | `/api/v1/public/site` | public | — | `200 {name, tagline, description, socialLinks, banner, registrationOpen, betaBadge, beta}`, `Cache-Control: public, max-age=60` | — |

Identity: `POST /api/v1/auth/register` gains `403 REGISTRATION_CLOSED`.

## 3. Rules and acceptance criteria

- [ ] Site name, tagline, description, social links, announcement banner, registration open or closed, beta flag display, trust-level thresholds, rate limits, quotas; validated, cached, audited
- [ ] Keys, types and defaults are code (`admin.facade.SiteSettingKeys`): `site.name` (1–60, `EdgeFromZero`), `site.tagline` (≤ 120), `site.description` (≤ 300), `site.socialLinks` (≤ 8 of `{name ≤ 30, url https ≤ 200}`), `site.banner` (≤ 200, empty = none), `site.betaBadge` (bool, true), `registration.open` (bool, true) (derived)
- [ ] Trust thresholds with ADR 0012's defaults: `trust.level1.readMinutes` 30, `.replies` 5, `.accountDays` 2; `trust.level2.replies` 20, `.accountDays` 10, `.maxUpheldReports` 0; level 2 values may not be below level 1's (derived)
- [ ] "Rate limits" are the forum's per-level limits (decision 23), `forum.limits.level<0-3>.threadsPerDay`, `.repliesPerDay`, `.linksPerPost` (empty = no limit), defaults (plan decision 44) level 0: 3, 20, 2 (ADR 0012); level 1: 10, 50, 5; level 2: 20, 100, no link limit; level 3: no limit at all; levels never lower than the one below; `forum.limits.imageMinLevel` 1 and `youtubeMinLevel` 2; the request limiter stays an environment setting (derived)
- [ ] Quotas in MB per member: `quota.contentImageMb` 200, `quota.forumImageMb` 50, `quota.journalImageMb` 500 (ADR 0010), each 1–10 000 (derived)
- [ ] `admin.facade.SiteSettings` gives typed reads (`get(SettingKey<T>)`) with the default when no row exists; a stored value that no longer validates falls back to the default and logs a warning without the value (derived)
- [ ] Cached in memory; a write evicts and reloads after commit, so the next read in the same instance sees it; with no row the table is empty and every read is the default (derived, decision 23)
- [ ] A save validates every key and all cross-key rules before writing any, in one transaction: one invalid key writes nothing (derived)
- [ ] Audit `setting.changed` per changed key (actor, target `setting`/key, `before`/`after` values; unchanged keys write nothing) in the same transaction (derived)
- [ ] `GET /api/v1/public/site` exposes only the fields listed; `beta` is `SITE_BETA` (`platform.site.beta`), `betaBadge` is the setting (derived)
- [ ] (hand-over to CMS-11) this feature defines `platform.site.beta` in `application.yml`, bound to the existing `SITE_BETA` with default `true` (plan decision 43), in one properties record other modules may read; a test with the variable unset reads `true` (derived)
- [ ] (slice B) with `registration.open = false`, `POST /api/v1/auth/register` answers `403 REGISTRATION_CLOSED` for everyone before any attempt counter or lookup; an OAuth login that would create an account redirects to `/auth/complete?error=REGISTRATION_CLOSED`; login of existing accounts, invitations and password reset are unaffected (derived)
- [ ] Tests: GET defaults, PUT each group, `null` reset, each validation and cross-key failure, cache visible after save, audit rows, public site, forbidden (Moderator; ADMIN without `mfa`), register open and closed, OAuth new account closed, existing login still works (derived)

## 4. Data and events

Migration `backend/src/main/resources/db/migration/admin/V202612110400__admin_site_settings.sql`: `admin.site_settings` (S, V:
`key VARCHAR(100)` with `site_settings_key_uq`, `value JSONB`; rows only for keys that differ from the default). No event
published. Audit through `AuditRecorder.record("admin", …)`. Facade: `admin.facade.SiteSettings`, `SettingKey<T>`,
`SiteSettingKeys`. Gives: (to FRM-14, IDN-15) the trust-level and limit keys with ADR 0012's defaults; (to CMS-07, FRM-14) the
quota keys; (to CMS-10, OPS-12) the site name and description; (to CMS-11) `platform.site.beta`. Identity depends on the
admin facade only.

## 5. Security

`SITE_SETTINGS` + `mfa: true`. Public site data holds no secret and no personal data. Social-link URLs are `https` only;
banner and names are plain text, rendered escaped. A change of `registration.open` or a trust threshold is audited with the
old value. Writing a setting never reads or writes another module's tables.

## 6. Frontend

`admin` chunk, menu "Settings" behind `<Can perm="SITE_SETTINGS">`: `/admin/settings` (`SettingsPage`, tabs Site, Registration,
Trust levels, Forum limits, Quotas; react-hook-form + zod mirroring the limits, "Reset to default" per field, field errors
from `SETTING_INVALID`). `public` chunk: `useSiteInfo()` (TanStack Query, stale 60 s); `PublicLayout` shows the Announcement
banner above the header (`role="status"`, no dismiss) and a Beta badge when `beta && betaBadge`; the site name is used in
the header; `RegisterPage` shows "Registration is closed" instead of the form when `registrationOpen` is false and maps
`REGISTRATION_CLOSED` in `errorMessages.ts` and on `/auth/complete`.

## 7. Result
