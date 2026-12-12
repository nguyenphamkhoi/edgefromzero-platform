# MIG-04 — Newsletter import

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | notification (+ frontend) |
| Status | Planned |
| Depends on | — |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 4, MIG-04 |

Slices: A notification · C frontend. Migration prefix `V2026121404` (no migration: `source` `kit` exists). Decisions 16,
25, 26 of the [phase plan](README.md); [ADR 0023](../../adr/0023-newsletter-in-the-platform-subscribers-imported-from-kit.md).

## 1. Goal

An Administrator uploads the Kit subscriber export, sees what the import would do, and imports it: confirmed Kit
subscribers become confirmed platform Subscribers, unsubscribed ones are kept so they are never mailed.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/admin/newsletter/subscribers/import?dryRun=&assumeConfirmed=` | `NEWSLETTER_SEND` (TOTP) | multipart `file` (CSV, ≤ 10 MB) | `200 {dryRun, rows, confirmedCreated, unsubscribedCreated, pendingUpgraded, existingUnchanged, skippedUnconfirmed, duplicatesMerged, refused: [{line, reason}]}` | `400 VALIDATION_FAILED`, `400 NEWSLETTER_IMPORT_INVALID` (no email column, no status column without `assumeConfirmed`, not CSV), `400 NEWSLETTER_IMPORT_TOO_LARGE` (> 50 000 rows), `403`, `413` |

Method name: `importKitSubscribers`. `refused` lists at most 200 rows (line number and reason), never an address.

## 3. Rules and acceptance criteria

- [ ] ADR 0023: Kit CSV upload in admin, dry run with counts, import as `CONFIRMED` or `UNSUBSCRIBED`, duplicates merged, audited
- [ ] Columns by header name, case and spaces ignored, with aliases: email (`email`, `email_address`), status (`status`, `state`), date (`created_at`, `subscribed_at`); other columns ignored (first names are not kept); RFC 4180 (quotes, doubled quotes, line breaks in quotes), `,` or `;` read from the header line, a UTF-8 BOM ignored (decision 16, derived)
- [ ] Status map (decision 16): `active`, `confirmed`, `cold` → `CONFIRMED`; `unsubscribed`, `cancelled`, `canceled`, `bounced`, `complained`, `blocked`, `inactive` → `UNSUBSCRIBED`; `unconfirmed`, `pending` → skipped; another value or an invalid address (NTF-06's email rule) → refused row; no status column → `400 NEWSLETTER_IMPORT_INVALID` unless `assumeConfirmed=true`, which reads every row as `CONFIRMED` (derived)
- [ ] Duplicates in the file (same lower-cased address) merged into one, `UNSUBSCRIBED` winning over `CONFIRMED`, counted in `duplicatesMerged` (derived)
- [ ] Existing platform rows are kept as they are (`existingUnchanged`), except `PENDING`, which takes the Kit status with its confirm token and expiry cleared (`pendingUpgraded`); new rows `source` `kit`, `CONFIRMED` with `confirmed_at` = Kit's date when it parses (ISO date or date-time) else the import time, or `UNSUBSCRIBED` with `unsubscribed_at` = the import time; written by the calling Administrator (derived)
- [ ] Two calls with the same file: `dryRun=true` reads, counts and stores nothing; the import runs in one transaction with batched upserts on `lower(email)` (≤ 1000 per statement), so a failure stores nothing; the same file imported twice → every row `existingUnchanged` the second time (derived)
- [ ] No email is sent by the import (no confirmation, no welcome); an issue sent afterwards reaches the imported `CONFIRMED` rows and never the `UNSUBSCRIBED` ones (test through NTF-07's recipient query) (derived)
- [ ] Audit `newsletter.imported` as `notification.audit.recorded` (actor the Administrator, target `newsletter-import`/a new UUID, `after` the counts; no address) on the real import only (derived)
- [ ] Tests: the reader on quoted fields, `;` separator and BOM; the status map; the five endpoint cases (success; `400` without an email column; `403` for a Moderator; `400 NEWSLETTER_IMPORT_TOO_LARGE`; the merge rules with existing `PENDING`, `CONFIRMED`, `UNSUBSCRIBED` rows, each test with its own address prefix) (derived)

## 4. Data and events

Table `notification.newsletter_subscribers` (DATABASE §8), no change. Package `notification.newsletter` (or a sub-package
`newsletter.kitimport`): `KitCsvReader` (domain, pure), `KitStatus`, `ImportKitSubscribers` (application),
`KitImportStore` (infrastructure). No event besides the audit; ARCHITECTURE §6.4 gains the action `newsletter.imported`.

## 5. Security

`NEWSLETTER_SEND` (Administrator, TOTP). Addresses are personal data: never logged, never in the response or the audit
entry; the uploaded file is read in memory (≤ 10 MB) and not stored. The response's refused rows carry line numbers only.

## 6. Frontend

Admin chunk: `/admin/newsletter/import` (a link "Import from Kit" on the newsletter page, `<Can perm="NEWSLETTER_SEND">`):
file picker, the "assume confirmed" checkbox with a one-line explanation, "Dry run" showing the counts and the refused
rows, "Import" enabled after a dry run of the same file, the final counts. Tests: the counts from a mocked response, the
error messages of the two codes, "Import" disabled before a dry run.

## 7. Result

Filled when built. To check with the real export (L1): its header names and status values against the dry run.
