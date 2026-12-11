# IDN-12 — Data export

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ common interface, + exporters in notification, content, forum, journal, + frontend) |
| Status | Done |
| Depends on | IDN-03, OPS-06, NTF-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, IDN-12 |

## 1. Goal

A member downloads one ZIP with everything the platform holds about them, built by a job from every module and delivered
by a single-use emailed link.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/me/exports` | authenticated | — | `202 {id, status: "REQUESTED"}` | `409 EXPORT_TOO_SOON` |
| GET | `/api/v1/me/exports` | authenticated | — | `200 [{id, status, requestedAt, readyAt, expiresAt}]` (own, newest first, ≤ 10) | — |
| POST | `/api/v1/public/exports/download` | public (the token is the authorisation) | `{token}` | `200 application/zip`, `Content-Disposition: attachment; filename="edgefromzero-export-<date>.zip"`, `Cache-Control: no-store` | `400 VALIDATION_FAILED`, `400 TOKEN_INVALID` |

## 3. Rules and acceptance criteria

- [x] `POST /api/v1/me/exports`: a job builds a ZIP of JSON files from every module's `PersonalDataExporter` (identity,
      content, forum, journal, notification) plus the account's uploads; email with a single-use link valid 24 h; one
      export per 24 h; the journal's part is complete (trades, images)
- [x] `common.export.PersonalDataExporter` (plan decision 20): `String section()`, `ExportPart export(UUID userId)` with
      JSON-serialisable data and a list of storage keys to include; each module implements it in its `facade` package;
      identity collects every bean (derived)
- [x] Phase 1 parts: identity (account fields, roles, sessions with IP and device, OAuth links, sanctions, TOTP enabled
      yes/no — never secrets or hashes —, data exports), notification (email deliveries of `user_id`: template, status,
      dates; no variables), content, forum, journal: an empty section `{"items": []}` until their phases fill it (the
      journal criterion is checked in Phase 3) (derived, gap 15)
- [x] One request per account per 24 h, counted from the last `REQUESTED`/`READY` row → `409 EXPORT_TOO_SOON` (derived,
      DATABASE §4)
- [x] Job `identity.exports` every minute: one `REQUESTED` row at a time (ShedLock keeps runs apart, no row lock); builds the ZIP
      streaming into `private/identity/exports/<yyyy>/<uuid>.zip` (files `<section>.json`, uploads under `files/`);
      marks `READY` with `expires_at` = +24 h, an `EXPORT_DOWNLOAD` token (24 h, `data {exportId}`) and
      `identity.export.ready`; a failure → `FAILED` (the member may ask again) (derived)
- [x] Download consumes the token once and streams the file; afterwards (or at expiry) the file is deleted by the
      `identity.token-cleanup` job and the row becomes `EXPIRED` (derived)
- [x] Audit `user.data-exported` when the ZIP is ready (ARCHITECTURE §7.3) (derived)
- [x] Slice B1: notification implements its exporter and subscribes `identity.export.ready` → `ACCOUNT_EXPORT_READY`
      (link `APP_PUBLIC_URL/account/export#token=<raw>`). Slice B2: empty exporters in content, forum, journal (derived)
- [x] Tests: request, too soon (clock), list own only; job builds a ZIP with the five sections and the avatar; download once
      (second → `TOKEN_INVALID`), expired; exporter unit tests; the event delivered twice sends one email

## 4. Data and events

Migration `V202612070420__identity_data_exports.sql` (DATABASE §4): `data_exports` (S): `user_id` fk, `status` check
`REQUESTED`/`READY`/`EXPIRED`/`FAILED`, `file_key VARCHAR(255)`, `ready_at`, `expires_at`; `data_exports_user_idx`
(`user_id`, `created_at DESC`). Events: `identity.export.ready` v1 sensitive `{userId, email, displayName, link,
expiresAt}` (ADR 0025), `identity.audit.recorded`.

## 5. Security

The ZIP is private storage, reachable only with the single-use token (256 bits, hashed). It never contains another
account's data, password hashes, TOTP secrets, recovery codes or tokens. The token travels in the fragment and a POST body
(plan decision 21).

## 6. Frontend

`account` chunk: `/account/privacy` (`PrivacyPage`) section "Export my data": request button, list of requests with
status; `/account/export` (`ExportDownloadPage`): reads `#token=`, POSTs it, saves the blob as a file.

## 7. Result

Slices A (identity), B1 (notification), B2 (content, forum, journal) and C (frontend) done.

- `common.export.PersonalDataExporter` (`section()`, `export(userId)` returning `ExportPart(data, files)`; `ExportPart.empty()`
  is `{"items": []}`). Implemented in each module's `facade` package: `identity.facade.IdentityDataExporter`,
  `notification.facade.NotificationDataExporter` (email deliveries: template, status, dates; no variables, no address),
  and the empty `ContentDataExporter`, `ForumDataExporter`, `JournalDataExporter`.
- Backend `identity.dataexport.{api,application,domain,infrastructure}`: `MyExportsController` (`POST` 202, `GET` list of
  the caller's own rows, at most 10), `ExportDownloadController` (`POST /api/v1/public/exports/download`, ZIP with
  `Content-Disposition` and `Cache-Control: no-store`), `RequestExport` (locks the account row, then the 24-hour check),
  `BuildExport` (job `identity.exports`: short transaction takes the row `FOR UPDATE SKIP LOCKED`, the ZIP goes into a temp
  file and into `FileStorage` with no transaction open, a second transaction marks `READY` and writes the token, the
  sensitive `identity.export.ready` and the audit `user.data-exported`; any failure marks `FAILED` and deletes the file),
  `ExportArchive` (`<section>.json` per exporter, uploads under `files/<key without its area>`), `DownloadExport`,
  `ExportCleanup` (called by `TokenCleanupJob`), `ExportErrorCode.EXPORT_TOO_SOON`.
- Notification: `ExportReadyEmailSubscriber` (`notification.export-ready-email`, `sendNow` of `ACCOUNT_EXPORT_READY`,
  not transactional, the inbox makes a repeated event send once).
- Migration `V202612101601__identity_data_exports.sql` (the spec's `V202612070420` was pre-assigned before the parallel
  workers; this session's workers use the `V2026121016` prefix). Event `identity.export.ready` v1 sensitive,
  `identity.audit.recorded` with action `user.data-exported`; ARCHITECTURE 6.4 and 11, DATABASE 4 and LOCAL_DEVELOPMENT
  (`platform.identity.exports-cron`, off in tests) updated. No new environment variable.
- Frontend `features/dataexport` (`ExportSection`, `ExportDownloadPage`, `useMyExports`, `useRequestExport`,
  `useDownloadExport`), `features/account/pages/PrivacyPage.tsx` at `/account/privacy` (menu item "Privacy", the page
  IDN-13 extends with its deletion section), `/account/export` page, `EXPORT_TOO_SOON` message, regenerated `api.ts`.
- Tests: unit `ExportRulesTest`, `RequestExportTest` (clock), `ExportArchiveTest`, `BuildExportTest`,
  `DownloadExportTest`, `ExportCleanupTest`, `IdentityDataExporterTest`, the three empty exporters,
  `ExportReadyEmailSubscriberTest`, web `MyExportsControllerTest`, `ExportDownloadControllerTest`; integration
  `DataExportIT` (request, too soon, two parallel requests, list own only, job builds the ZIP with the five sections and
  the avatar and no password hash, download once then `TOKEN_INVALID`, expired, wrong purpose, clean-up),
  `ExportReadyEmailSubscriberIT` (the same event twice sends one email), `NotificationDataExporterIT`; frontend
  `ExportSection.test.tsx`, `ExportDownloadPage.test.tsx`, `api.test.ts`.
- Deviations: (1) The identity section holds account fields, roles, whether a password is set, whether TOTP is on
  (`totpEnabled`: a confirmed row in `totp_factors`, IDN-09), the sanctions (`sanctions`: kind, reason, issued, until,
  lifted; IDN-16), sessions (IP, device), the OAuth links (`oauthLinks`: provider, address at link, link date; added in the IDN-08
  integration, with a line in `IdentityDataExporterTest` and `DataExportIT`) and the export requests.
  (2) The 24-hour rule counts every row except `FAILED` (by
  `created_at`), not only `REQUESTED`/`READY`, so a downloaded (hence `EXPIRED`) export still blocks a new one for the day.
  (3) A download marks the export `EXPIRED` at once (`expires_at` = the download time) and the `identity.token-cleanup`
  job deletes the file (`file_key` becomes null); a `READY` row past `expires_at` is expired by the same job. (4) The
  download token's `data.exportId` is read by an own `UPDATE ... RETURNING` in `JdbcExportStore`, not through
  `OneTimeTokenStore.consume` (which returns only the user id), to leave that interface to its other users. (5) The ZIP
  is built into a temp file because `FileStorage.put` needs the size; the JSON sections stream entry by entry. (6)
  `/account/export` is mounted outside `RequireAuth` in `router.tsx` (the token authorises the download; the guard's login
  redirect would drop the `#token`), still in the lazy `account` chunk. (7) `ModuleSqlBoundaryTest` accepts the event
  type `identity.export.ready` as an event literal (its verb is "ready", the test allowed only past tenses). (8) The
  controller methods are named `requestMyExport`, `listMyExports`, `downloadExport`: springdoc builds operation ids from
  method names, and `list` would have renamed the audit log's operation in the generated types.
- Verified 2026-12-10 on the work machine (Docker), each `(cd backend && ./mvnw -B clean verify -Dit.requireDocker=true
  -Dmodule=<m>)` green for identity (361 unit + 77 integration), notification, content, forum, journal, common;
  `./mvnw spotless:check` green; `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test` (112
  tests) and `build` (bundle check) green.
- Integration 2026-12-10 (squash of `feat/IDN-12-data-export` into `feat/phase-1/build` after IDN-07, IDN-09, IDN-14 and
  IDN-16): conflicts in `application.properties` (test), `ARCHITECTURE.md` (§6.4 rows `identity.export.ready` and
  `<module>.audit.recorded`), `groups/account.tsx`, `router.tsx` (the `/account/export` route added to the new
  `PublicLayout` tree), `errorMessages.ts` and `api.ts` (regenerated with `sh scripts/gen-api.sh`), all kept on both
  sides. `AccountData` gained `totpEnabled` and `sanctions` (read from `totp_factors` and `sanctions`), with a line in
  `IdentityDataExporterTest` and in `DataExportIT` (a confirmed TOTP factor and a mute appear in `identity.json`, the
  secret does not). Checks, each green: `./mvnw -B clean verify -Dit.requireDocker=true -Dmodule=<m>` for identity (535
  unit, 1 skipped as before, + 122 integration), notification (75 + 32), content, forum, journal (23 each, the
  boundary tests; the exporters are empty) and app (36 + 10); `spotless:check`; frontend `format:check`, `lint`,
  `typecheck`, `test` (165 tests) and `build`.

- Review fix: the clean-up job deletes a file only one hour (`ExportRules.FILE_GRACE`) after `expires_at` (a download sets it to the
  download time), so a slow download is not cut by the job; a download stream closed before its last byte marks the export `FAILED`
  (`ExportStore.markDownloadFailed`, one statement), which the 24-hour rule does not count, so a dropped connection does not block a
  new request for a day (the file of such a row is deleted by the same clean-up). Tests: `ExportCleanupTest`, `DownloadExportTest`.
- Review fix: `BuildExport` no longer claims the row with `FOR UPDATE SKIP LOCKED` (the lock ended with its transaction, so it
  protected nothing); ShedLock keeps two runs apart and the conditional `markReady` lets only one run publish if two ever built the
  same row (the other deletes its file). No new status, no migration.
- Review fix: `saveFile` revokes the object URL 10 s after the click instead of at once (`saveFile.test.ts`).