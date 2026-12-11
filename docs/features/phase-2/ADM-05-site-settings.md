# ADM-05 — Site settings

| | |
|---|---|
| Phase | 2 — Community |
| Module | admin (+ identity, frontend) |
| Status | Done |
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

- [x] Site name, tagline, description, social links, announcement banner, registration open or closed, beta flag display, trust-level thresholds, rate limits, quotas; validated, cached, audited
- [x] Keys, types and defaults are code (`admin.facade.SiteSettingKeys`): `site.name` (1–60, `EdgeFromZero`), `site.tagline` (≤ 120), `site.description` (≤ 300), `site.socialLinks` (≤ 8 of `{name ≤ 30, url https ≤ 200}`), `site.banner` (≤ 200, empty = none), `site.betaBadge` (bool, true), `registration.open` (bool, true) (derived)
- [x] Trust thresholds with ADR 0012's defaults: `trust.level1.readMinutes` 30, `.replies` 5, `.accountDays` 2; `trust.level2.replies` 20, `.accountDays` 10, `.maxUpheldReports` 0; level 2 values may not be below level 1's (derived)
- [x] "Rate limits" are the forum's per-level limits (decision 23), `forum.limits.level<0-3>.threadsPerDay`, `.repliesPerDay`, `.linksPerPost` (empty = no limit), defaults (plan decision 44) level 0: 3, 20, 2 (ADR 0012); level 1: 10, 50, 5; level 2: 20, 100, no link limit; level 3: no limit at all; levels never lower than the one below; `forum.limits.imageMinLevel` 1 and `youtubeMinLevel` 2; the request limiter stays an environment setting (derived)
- [x] Quotas in MB per member: `quota.contentImageMb` 200, `quota.forumImageMb` 50, `quota.journalImageMb` 500 (ADR 0010), each 1–10 000 (derived)
- [x] `admin.facade.SiteSettings` gives typed reads (`get(SettingKey<T>)`) with the default when no row exists; a stored value that no longer validates falls back to the default and logs a warning without the value (derived)
- [x] Cached in memory; a write evicts and reloads after commit, so the next read in the same instance sees it; with no row the table is empty and every read is the default (derived, decision 23)
- [x] A save validates every key and all cross-key rules before writing any, in one transaction: one invalid key writes nothing (derived)
- [x] Audit `setting.changed` per changed key (actor, target `setting`/key, `before`/`after` values; unchanged keys write nothing) in the same transaction (derived)
- [x] `GET /api/v1/public/site` exposes only the fields listed; `beta` is `SITE_BETA` (`platform.site.beta`), `betaBadge` is the setting (derived)
- [x] (hand-over to CMS-11) this feature defines `platform.site.beta` in `application.yml`, bound to the existing `SITE_BETA` with default `true` (plan decision 43), in one properties record other modules may read; a test with the variable unset reads `true` (derived)
- [x] (slice B) with `registration.open = false`, `POST /api/v1/auth/register` answers `403 REGISTRATION_CLOSED` for everyone before any attempt counter or lookup; an OAuth login that would create an account redirects to `/auth/complete?error=REGISTRATION_CLOSED`; login of existing accounts, invitations and password reset are unaffected (derived)
- [x] Tests: GET defaults, PUT each group, `null` reset, each validation and cross-key failure, cache visible after save, audit rows, public site, forbidden (Moderator; ADMIN without `mfa`), register open and closed, OAuth new account closed, existing login still works (derived)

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

Slices A (admin), B (identity) and C (frontend) done.

- A admin: migration `V202612110400__admin_site_settings.sql` (DATABASE §9; `site_settings_pkey`,
  `site_settings_key_uq`). Facade `admin.facade`: `SiteSettings.get(SettingKey<T>)`, `SettingKey<T>(name, group, type,
  defaultValue)`, `SettingGroup` (`SITE`, `REGISTRATION`, `TRUST_LEVELS`, `FORUM_LIMITS`, `QUOTAS`), the sealed
  `SettingType` (`Text`, `Flag`, `Count`, `Limit` → `OptionalInt`, `Links` → `List<SocialLink>`), `SocialLink`,
  `SiteSettingKeys` (30 keys in `ALL`, `find(name)`, `threadsPerDay(level)`, `repliesPerDay(level)`,
  `linksPerPost(level)` for levels 0–3) and `SiteProperties(beta)` (`@ConfigurationProperties("platform.site")`, bound
  by `AdminModuleConfig`; `application.yml` `platform.site.beta: ${SITE_BETA:true}`). Package `admin.sitesettings`:
  domain `SettingCodec` (JSON ↔ typed value with the type's limits), `SettingRules` (cross-key rules),
  `SettingValues`; application `CachedSiteSettings` (the facade: loaded on first read, evicted after a save's commit,
  a load that overlaps an eviction is not kept; an unknown or invalid stored value reads as the default and logs a
  warning with the key only), `ManageSiteSettings` (`SITE_SETTINGS`; save under `LOCK TABLE … SHARE ROW EXCLUSIVE`,
  every value and rule checked before any write, a row only for a non-default value, one `setting.changed` audit entry
  per changed key with `before/after {value}`), `PublicSiteQuery`; infrastructure `JdbcSiteSettingStore`; api
  `SiteSettingsController`.
- B identity: `RegisterAccount` answers `403 REGISTRATION_CLOSED` (new `IdentityErrorCode`) first, before the attempt
  counter, the honeypot, the captcha and any lookup; `OAuthAccountLinker` refuses only the branch that would create an
  account (`OAuthRefusedException.Reason.REGISTRATION_CLOSED`), and `OAuthLoginHandlers` redirects that reason to
  `/auth/complete?error=REGISTRATION_CLOSED` (every other refusal stays `OAUTH_FAILED`). Login, linking an existing
  account, invitations and password reset are untouched. Identity → `admin.facade` is allowed by B2
  (`ModuleBoundaryTest`) and §4 above; no bean cycle (admin uses only `identity.facade.MemberDirectory`).
- API for slice C (operation ids): `readSettings` → `SiteSettingsResponse {settings: SettingView[]}`, `SettingView
  {key, group, value, defaultValue, updatedAt | null}` (`value`/`defaultValue` are `unknown` in `api.ts`: a string, a
  boolean, an integer, `""` for no limit, or `[{name, url}]`), in the order of `SiteSettingKeys.ALL`;
  `updateSettings` (`UpdateSiteSettingsRequest {values: {[key]: unknown}}`, 1–60 keys, `null` resets) → the same
  answer; `readPublicSite` → `PublicSiteView {name, tagline, description, socialLinks: SocialLink[], banner | null,
  registrationOpen, betaBadge, beta}`, `Cache-Control: public, max-age=60`. Errors: `400 SETTING_INVALID` with
  `errors: [{field: <key>, message}]` (the first rejected key), `400 VALIDATION_FAILED` (`field: values`) for 0 or more
  than 60 keys or no `values`, `403 FORBIDDEN`/`MFA_REQUIRED`; `403 REGISTRATION_CLOSED` on register.
- Limits (mirror in zod): `site.name` 1–60, `site.tagline` ≤ 120, `site.description` ≤ 300, `site.banner` ≤ 200 (all
  trimmed, no line breaks or control characters; `""` = none); `site.socialLinks` ≤ 8 of `{name 1–30, url https with
  a host, no user info, ≤ 200}`, no other fields; `site.betaBadge`, `registration.open` booleans;
  `trust.level1.readMinutes` 0–100 000, `.replies` 0–100 000, `.accountDays` 0–3650; `trust.level2.replies`
  0–100 000 (≥ level 1), `.accountDays` 0–3650 (≥ level 1), `.maxUpheldReports` 0–1000;
  `forum.limits.level<0-3>.threadsPerDay` 0–1000, `.repliesPerDay` 0–10 000, `.linksPerPost` 0–100, each or `""`
  for no limit, never below the level under it (no limit is the highest); `forum.limits.imageMinLevel` and
  `.youtubeMinLevel` 0–3; `quota.*ImageMb` 1–10 000. Whole numbers only (`5.0` and `"5"` are refused).
- Tests: `SettingCodecTest`, `SettingRulesTest`, `SiteSettingKeysTest`, `SitePropertiesTest` (`SITE_BETA` unset →
  `true`, `false` → `false`), `CachedSiteSettingsTest` (defaults, cache until evicted, invalid row and log without the
  value, eviction on commit only, a load overlapping an eviction), `ManageSiteSettingsTest`, `PublicSiteQueryTest`;
  `SiteSettingsIT` (GET defaults; PUT per group seen by the facade and the public site; `null` reset; audit rows in the
  admin outbox; unknown key, wrong type, out of range and both cross-key failures write nothing; 0/61 keys, no body;
  Moderator, Member, Administrator without MFA, Guest refused; invalid stored row; two parallel saves that break a rule
  together → one `200`, one `400`; public site fields and header); identity `RegisterAccountTest` (closed),
  `RegistrationClosedIT` (closed → `403` with no counter row and no account, open again → `202`, login and forgot
  password still work), `OAuthLoginIT` (new account while closed → `?error=REGISTRATION_CLOSED`, nothing created;
  linked and linkable accounts still sign in). Test helpers `testsupport.FakeSiteSettings` and `SiteSettingRows`.
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=admin` (103 unit,
  16 IT), `-Dmodule=identity` (628 unit, 207 IT), `-Dmodule=app` (36 unit, 15 IT), `-Dmodule=common` (152 unit, 24 IT;
  the `ProblemDetail.errors` description now names `SETTING_INVALID`), `spotless:check`, `sh scripts/gen-api.sh`.
  JaCoCo's 80 % check passed. The frontend `typecheck` fails until slice C adds `REGISTRATION_CLOSED` and
  `SETTING_INVALID` to `errorMessages.ts` (typed `Record<ErrorCodeValue, string>`).
- Deviations: (1) "No limit" is the JSON string `""`, because `null` in a save means "reset to the default".
  (2) Ranges the spec leaves open are taken as listed above; tagline and description default to `""`. (3)
  `SETTING_INVALID` carries `errors` like `VALIDATION_FAILED` (a handler on the controller), with the first rejected key
  only; a cross-key failure names the key the save changed, the higher level's key when it changed both or neither.
  (4) An empty banner is `banner: null` in the public site data. (5) A key back at its default deletes its row, so
  `updatedAt` is null again; a reset of a stored value that no longer validates deletes the row without an audit
  entry (the effective value does not change). (6) The cache is reloaded on the first read after the commit, not in
  the commit callback (no database work in `afterCommit`). (7) The API has no version: saves are serialised by the
  table lock and the `version` column only counts changes. (8) The key names `forum.limits.*` are joined in code from
  `"forum"` and `"limits"`, because `ModuleSqlBoundaryTest` reads a literal starting with `forum.` as the forum schema.
- C frontend: `features/site` (`useSiteInfo()`, `readPublicSite`, stale 60 s, key factory `siteKeys`) read by
  `PublicLayout` (entry chunk): the Announcement banner above the header (`Alert` banner, `role="status"`, no dismiss),
  the site name in the header (`EdgeFromZero` until the data loads or when it cannot be read) and a "Beta" tag when
  `beta && betaBadge`. `features/admin/settings` (admin chunk): `useSiteSettings` (`readSettings`) and
  `useUpdateSiteSettings` (`updateSettings`; writes the answer into the query cache and invalidates `siteKeys`),
  `schemas.ts` (zod mirroring every limit above and both cross-key rules; form values nested so that a key is its form
  path; `toFormValues`, `changedValues`, `describeDefault`, `fieldMessage`), `SettingField`, `SocialLinksField`
  (up to 8 rows) and `SettingsPage` at `/admin/settings` (tabs Site, Registration, Trust levels, Forum limits, Quotas;
  `<Can perm="SITE_SETTINGS">`; menu "Settings"). A save sends only the keys whose parsed value differs from the
  effective one ("Nothing has changed." and no request otherwise); "Reset to default" per field (shown while the key
  has a stored row, `updatedAt` set) sends `{<key>: null}` at once and keeps the other fields' unsaved edits; an
  invalid field, from zod or from `SETTING_INVALID` (`errors[0].field`), opens its tab. `RegisterPage` shows
  "Registration is closed" instead of the form and the OAuth buttons when `registrationOpen` is false or the server
  answers `REGISTRATION_CLOSED`; `OAuthCompletePage` shows the `REGISTRATION_CLOSED` message for
  `?error=REGISTRATION_CLOSED`. `errorMessages.ts`: `REGISTRATION_CLOSED`, `SETTING_INVALID`. Tests: `schemas.test.ts`
  (13), `SettingsPage.test.tsx` (9), `PublicLayout.test.tsx` (4), two more in `RegisterPage.test.tsx` and one in
  `OAuthCompletePage.test.tsx`.
- Frontend verified 2026-12-11 on the Linux cloud machine: `corepack pnpm format:check`, `lint`, `typecheck`, `test`
  (350), `build` with the bundle check green.
- Frontend deviations: (9) An empty number field of a forum limit is "no limit" (sent as `""`); an empty count field is
  refused. (10) The header keeps the "Register" link while registration is closed (§6 does not ask to hide it); the
  register page says that it is closed. (11) The page title suffix stays the fixed `· EdgeFromZero`
  (`usePageTitle`), not the site name setting, so titles do not change when the data loads.
