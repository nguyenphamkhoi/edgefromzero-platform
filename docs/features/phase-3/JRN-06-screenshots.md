# JRN-06 — Screenshots

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Planned |
| Depends on | JRN-02 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-06 |

Slices: A journal · C frontend. Migration prefix `V2026121306`.

## 1. Goal

A member attaches chart screenshots to a trade (uploaded, pasted from the clipboard, or a TradingView snapshot link) at
the stage they belong to; the images stay private to the owner and count against a per-member quota.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/journal/trades/{id}/images` | `JOURNAL_USE` | multipart `file` (PNG or JPEG), `stage`, `caption?` | `201 {image}` | `400 IMAGE_INVALID`, `400 VALIDATION_FAILED`, `413 IMAGE_TOO_LARGE`, `404 TRADE_NOT_FOUND`, `409 QUOTA_EXCEEDED`, `409 TRADE_IMAGE_LIMIT` |
| POST | `/api/v1/journal/trades/{id}/image-links` | `JOURNAL_USE` | `{url, stage, caption?}` | `201 {image}` | `400 TRADINGVIEW_LINK_INVALID`, `400 VALIDATION_FAILED`, `404 TRADE_NOT_FOUND`, `409 TRADE_IMAGE_LIMIT` |
| GET | `/api/v1/journal/trades/{id}/images` | `JOURNAL_USE` | — | `200 [{id, stage, kind, contentPath, externalUrl, width, height, bytes, caption, createdAt}]` by stage, then time | `404 TRADE_NOT_FOUND` |
| PUT | `/api/v1/journal/images/{id}` | `JOURNAL_USE` | `{stage, caption}` | `200 {image}` | `400`, `404 IMAGE_NOT_FOUND` |
| GET | `/api/v1/journal/images/{id}/content` | `JOURNAL_USE` | — | `200` the bytes, `Content-Type` image/png or image/jpeg, `Cache-Control: private, no-store`, `X-Content-Type-Options: nosniff` | `404 IMAGE_NOT_FOUND` (also for a link) |
| DELETE | `/api/v1/journal/images/{id}` | `JOURNAL_USE` | — | `204` | `404 IMAGE_NOT_FOUND` |
| GET | `/api/v1/journal/storage` | `JOURNAL_USE` | — | `200 {usedBytes, quotaBytes}` | — |

`stage` is `BEFORE_ENTRY`, `AT_ENTRY`, `AT_EXIT` or `REVIEW`; `kind` `FILE` or `LINK`; `contentPath` is the API path of
the bytes for a file, null for a link. Method names: `uploadTradeImage`, `addTradeImageLink`, `listTradeImages`,
`updateTradeImage`, `getTradeImageContent`, `deleteTradeImage`, `getJournalStorage`.

## 3. Rules and acceptance criteria

- [ ] Upload, paste from the clipboard, or a TradingView snapshot link (`tradingview.com/x/…`, stored as a link, not fetched); stages before entry / at entry / at exit / review; EXIF stripped (OPS-06); per-user quota 500 MB with usage shown; served privately; delete
- [ ] Uploads go through `common.storage.ImageProcessor` (PNG and JPEG only, ≤ 10 MB, ≤ 40 megapixels, re-encoded, which drops EXIF) and `FileStorage` with the key `private/journal/<yyyy>/<uuid>.<png or jpg>`; a test uploads a JPEG with EXIF GPS data and finds none in the served bytes (derived)
- [ ] Quota (decision 19): `quota.journalImageMb` of `admin.facade.SiteSettings` (default 500); the upload's transaction adds the bytes with one conditional `UPDATE journal.storage_usage SET bytes = bytes + :n WHERE user_id = :u AND bytes + :n <= :limit` (row created on first use); 0 rows → `409 QUOTA_EXCEEDED`; two parallel uploads near the limit cannot both pass (multi-thread test); a delete subtracts; the file is written before the commit and removed when the transaction rolls back, deleted after the commit on a delete (`AfterCommitDeletion`) (derived)
- [ ] At most 20 images (files and links) per trade (`409 TRADE_IMAGE_LIMIT`); caption ≤ 200 plain text (derived)
- [ ] A link must match `^https://(www\.)?tradingview\.com/x/[A-Za-z0-9]+/?$` (`400 TRADINGVIEW_LINK_INVALID`); it is stored and shown as a link opening in a new tab with `rel="noopener noreferrer"`; the server never requests it and the page never embeds it (derived)
- [ ] The content endpoint checks the owner before opening the file; a key is parsed with the `journal` prefix only (derived)
- [ ] Deleting the trade (JRN-02), undoing an import (JRN-03) and the account deletion delete the image rows, adjust `storage_usage` and delete the files after the commit (derived)
- [ ] Another member's trade or image → `404`, also for an Administrator's token; image metadata (stage, caption, key, size) is in the data export, the files are not copied into it (derived)

## 4. Data and events

DATABASE §7 `trade_images` (S): `user_id`, `trade_id` (foreign key with `user_id`, `ON DELETE CASCADE` for the rows; the
files are deleted by the code that deletes), `stage`, `file_key` (or null), `external_url` (or null), `bytes`, `width`,
`height`, `caption`; `trade_images_source_chk` (exactly one of key and URL), `trade_images_stage_chk`, index
(`trade_id`), (`user_id`). `storage_usage`: `user_id` primary key, `bytes BIGINT ≥ 0`, `updated_at`. Migration
`V202612130600__journal_trade_images.sql`. Package `journal.image`; `StorageQuota` implemented for `journal`. No event.

## 5. Security

`JOURNAL_USE`; `user_id = :sub`; private area only, never under `/media`; no admin access. Upload limits by
`ImageProcessor`; general request rate limits apply. Not audited.

## 6. Frontend

Journal chunk: `TradeImagesPanel` on `/journal/trades/:id` (grouped by stage; drop zone and file picker; a paste
listener on the panel takes an image from the clipboard, asks for the stage with the last one preselected; "Add
TradingView link"; caption and stage edit; delete with confirmation; the usage meter "x MB of 500 MB"). Private images
load as blobs through the API client (`useJournalImage(id)` → object URL, revoked on unmount), never as a bare
`<img src>` to the API (decision 19). Tests: paste uploads, a wrong link shows the error, the quota error is shown.

## 7. Result
