# CMS-07 — Post images

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Planned |
| Depends on | CMS-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-07 |

Slices: A content · C frontend

## 1. Goal

An Author uploads or pastes images into the editor and picks a Cover; no Post is submitted or published with an image that
lacks alt text, and images no Post uses are swept.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/posts/images` | `POST_IMAGE_UPLOAD`, `mfa: true` | multipart `file` (PNG or JPEG, ≤ 10 MB), `alt?` (≤ 200) | `201 {id, key, url, width, height, bytes}`, `url` = `/media/content/<yyyy>/<uuid>.<ext>` | `400 IMAGE_INVALID`, `400 VALIDATION_FAILED`, `403`, `409 QUOTA_EXCEEDED`, `413 IMAGE_TOO_LARGE` |

The alt check adds one error to CMS-02's submit and approve and to CMS-01's edit of a `PUBLISHED` post:
`409 POST_IMAGE_ALT_MISSING`. Controller method `uploadPostImage`.

## 3. Rules and acceptance criteria

- [ ] Upload or paste into the editor (OPS-06), alt text required before publishing; images under `public/content/`
- [ ] Upload goes through `FileStorage` and `ImageProcessor` of OPS-06 (header check, re-encode, no EXIF); the key is `StorageKey.newKey(PUBLIC, "content", ext, clock)`, never from the client; a row is written in the same request (derived, ADR 0010)
- [ ] Quota: the uploader's stored bytes (sum of `post_images.bytes` by `created_by`) plus the new file must not exceed `SiteSettings` `quota.contentImageMb` (ADM-05, default 200); over it is `409 QUOTA_EXCEEDED` and nothing is stored (derived)
- [ ] Alt text: every `<img>` of `body_html` needs a non-blank `alt` and a cover needs `cover_alt` (CMS-01); a post failing it cannot be submitted, approved, or edited while `PUBLISHED` (`409 POST_IMAGE_ALT_MISSING`); a `DRAFT` may keep images without alt (derived)
- [ ] A post body may reference only images under `/media/content/` (anything else, also another module's `/media/…` key, is `400 VALIDATION_FAILED`); saving a post sets `post_id` on the `post_images` rows its body and cover refer to (derived)
- [ ] (hand-over from CMS-01) the cover key accepted only under `public/content/` still holds, and the editor's cover picker offers uploaded images or a new upload; alt text for the cover is asked in the same dialog
- [ ] Job `content.image-sweep` (weekly, Sunday 04:30 UTC, cron from `platform.content.image-sweep-cron`, `@SchedulerLock`, tests disable it): deletes, in batches of 200, rows older than a day that no `posts.body_html`, `posts.cover_key` or `post_revisions.body_html` refers to, and their files after the commit; a second run changes nothing; an image still used by a revision (restore) is kept (derived, ARCHITECTURE §11)
- [ ] `ContentDataExporter` adds the member's uploaded images (key, alt, bytes, date) to `content.json`; the files stay with the posts (derived, decision 33)
- [ ] Tests: upload success (PNG, JPEG with GPS EXIF comes out clean), `IMAGE_INVALID` (GIF, renamed text), `IMAGE_TOO_LARGE`, `QUOTA_EXCEEDED`, forbidden (Moderator; Author without `mfa`), the alt check at submit, approve and published edit, the sweep keeps used and recent images and removes an old orphan (derived)

## 4. Data and events

Migration `backend/src/main/resources/db/migration/content/V202612111500__content_post_images.sql`: `content.post_images` (S: `post_id`
nullable foreign key and index, `file_key` unique, `alt` ≤ 200 (the text given at upload; the `<img alt>` in the body is
what the check reads), `width`, `height`, `bytes`; index on `created_by` for the quota). No event; the sweep is not audited.
Facade used: `admin.facade.SiteSettings` (quota). `StorageQuota` for content counts `post_images.bytes` per uploader.

## 5. Security

`POST_IMAGE_UPLOAD` (Authors, Administrators) with `mfa: true`. Magic bytes, size and megapixels checked before decoding
(OPS-06); every file re-encoded; quota before the write. Images are public by design (`/media/` served by Caddy) so never
upload private material: the editor says so. Alt text is plain text, rendered escaped. A failed commit removes the file
after the transaction.

## 6. Frontend

`admin` chunk, in the editor chunk: an image button (file picker) and paste or drop of a clipboard image upload through
`POST /api/v1/posts/images` with a progress bar and the mapped messages (`IMAGE_INVALID`, `IMAGE_TOO_LARGE`,
`QUOTA_EXCEEDED`), insert an image node, and ask for its alt text at once (a node without alt gets a red outline and blocks
"Submit" with a message). Cover picker dialog: the post's and the author's recent uploads, upload, alt text field. Client
check: type and 10 MB before sending. `errorMessages.ts` gets `POST_IMAGE_ALT_MISSING`.

## 7. Result
