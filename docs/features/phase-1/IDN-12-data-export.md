# IDN-12 — Data export

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | identity (+ common interface, + exporters in notification, content, forum, journal, + frontend) |
| Status | Planned |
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

- [ ] `POST /api/v1/me/exports`: a job builds a ZIP of JSON files from every module's `PersonalDataExporter` (identity,
      content, forum, journal, notification) plus the account's uploads; email with a single-use link valid 24 h; one
      export per 24 h; the journal's part is complete (trades, images)
- [ ] `common.export.PersonalDataExporter` (plan decision 20): `String section()`, `ExportPart export(UUID userId)` with
      JSON-serialisable data and a list of storage keys to include; each module implements it in its `facade` package;
      identity collects every bean (derived)
- [ ] Phase 1 parts: identity (account fields, roles, sessions with IP and device, OAuth links, sanctions, TOTP enabled
      yes/no — never secrets or hashes —, data exports), notification (email deliveries of `user_id`: template, status,
      dates; no variables), content, forum, journal: an empty section `{"items": []}` until their phases fill it (the
      journal criterion is checked in Phase 3) (derived, gap 15)
- [ ] One request per account per 24 h, counted from the last `REQUESTED`/`READY` row → `409 EXPORT_TOO_SOON` (derived,
      DATABASE §4)
- [ ] Job `identity.exports` every minute: one `REQUESTED` row at a time (`FOR UPDATE SKIP LOCKED`); builds the ZIP
      streaming into `private/identity/exports/<yyyy>/<uuid>.zip` (files `<section>.json`, uploads under `files/`);
      marks `READY` with `expires_at` = +24 h, an `EXPORT_DOWNLOAD` token (24 h, `data {exportId}`) and
      `identity.export.ready`; a failure → `FAILED` (the member may ask again) (derived)
- [ ] Download consumes the token once and streams the file; afterwards (or at expiry) the file is deleted by the
      `identity.token-cleanup` job and the row becomes `EXPIRED` (derived)
- [ ] Audit `user.data-exported` when the ZIP is ready (ARCHITECTURE §7.3) (derived)
- [ ] Slice B1: notification implements its exporter and subscribes `identity.export.ready` → `ACCOUNT_EXPORT_READY`
      (link `APP_PUBLIC_URL/account/export#token=<raw>`). Slice B2: empty exporters in content, forum, journal (derived)
- [ ] Tests: request, too soon (clock), list own only; job builds a ZIP with the five sections and the avatar; download once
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

