# CMS-07 — Post images

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Done |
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

- [x] Upload or paste into the editor (OPS-06), alt text required before publishing; images under `public/content/`
- [x] Upload goes through `FileStorage` and `ImageProcessor` of OPS-06 (header check, re-encode, no EXIF); the key is `StorageKey.newKey(PUBLIC, "content", ext, clock)`, never from the client; a row is written in the same request (derived, ADR 0010)
- [x] Quota: the uploader's stored bytes (sum of `post_images.bytes` by `created_by`) plus the new file must not exceed `SiteSettings` `quota.contentImageMb` (ADM-05, default 200); over it is `409 QUOTA_EXCEEDED` and nothing is stored (derived)
- [x] Alt text: every `<img>` of `body_html` needs a non-blank `alt` and a cover needs `cover_alt` (CMS-01); a post failing it cannot be submitted, approved, or edited while `PUBLISHED` (`409 POST_IMAGE_ALT_MISSING`); a `DRAFT` may keep images without alt (derived)
- [x] A post body may reference only images under `/media/content/` (anything else, also another module's `/media/…` key, is `400 VALIDATION_FAILED`); saving a post sets `post_id` on the `post_images` rows its body and cover refer to (derived)
- [x] (hand-over from CMS-01) the cover key accepted only under `public/content/` still holds, and the editor's cover picker offers uploaded images or a new upload; alt text for the cover is asked in the same dialog
- [x] Job `content.image-sweep` (weekly, Sunday 04:30 UTC, cron from `platform.content.image-sweep-cron`, `@SchedulerLock`, tests disable it): deletes, in batches of 200, rows older than 7 days (decision 47) that no `posts.body_html`, `posts.cover_key` or `post_revisions.body_html` refers to, and their files after the commit; a second run changes nothing; an image still used by a revision (restore) is kept (derived, ARCHITECTURE §11)
- [x] `ContentDataExporter` adds the member's uploaded images (key, alt, bytes, date) to `content.json`; the files stay with the posts (derived, decision 33)
- [x] Tests: upload success (PNG, JPEG with GPS EXIF comes out clean), `IMAGE_INVALID` (GIF, renamed text), `IMAGE_TOO_LARGE`, `QUOTA_EXCEEDED`, forbidden (Moderator; Author without `mfa`), the alt check at submit, approve and published edit, the sweep keeps used and recent images and removes an old orphan (derived)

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

Slices A (content) and C (frontend) done.

- A content: migration `V202612111500__content_post_images.sql` (`content.post_images`, S columns, `post_id` with
  `post_images_post_fk` `ON DELETE SET NULL` and its index, `post_images_file_key_uq`, `post_images_file_key_chk`
  (`public/content/…` png or jpg), `alt` ≤ 200 and not blank, positive `width`, `height`, `bytes`; indexes
  (`created_by`, `created_at DESC`) and (`created_at`); DATABASE §5). Domain: `BodyImages` (the body's `<img>` with
  jsoup: only `/media/content/…` sources, the alt check, the keys). Application: `PostImageStore` (it extends
  `StorageQuota`: `used(userId, "content")` sums `bytes` by `created_by`; `JdbcPostImageStore`), `PostImages`
  (`uploadPostImage`: `ImageProcessor` with `ImageLimits.standard()`, the quota from `SiteSettingKeys.QUOTA_CONTENT_IMAGE_MB`
  through `QuotaGuard` before the write, `StorageKey.newKey(PUBLIC, "content", ext, clock)`, the row in the same
  transaction, the file removed on a failed insert and on any rollback after the method; `listRecentPostImages`),
  `ImageSweep` (one batch of 200 per transaction, rows locked `FOR UPDATE SKIP LOCKED`, files through
  `AfterCommitDeletion`), `PostImageExport` (`ContentDataExporter` adds `images`: key, alt, bytes, upload time).
  `ManagePosts`: every save refuses a body `<img>` outside `/media/content/…` (`400 VALIDATION_FAILED`), a cover key
  without a `post_images` row (`400 VALIDATION_FAILED`; the CMS-01 hand-over), refuses an edit of a Published post whose
  body has an image without alt (`409 POST_IMAGE_ALT_MISSING`), and sets `post_id` on the rows its body and Cover refer
  to; `PostWorkflow.submitPost` and `approvePost` refuse a body image without alt (`409 POST_IMAGE_ALT_MISSING`). Job
  `ImageSweepJob` (`content.image-sweep`, `0 30 4 * * SUN` UTC from `platform.content.image-sweep-cron`, `-` in tests,
  `@SchedulerLock`, at most 500 batches a run).
- API (operation ids): `uploadPostImage` (multipart `file`, form field `alt`; `201 PostImageView` `{id, key, url, width,
  height, bytes, alt, createdAt}`), `listRecentPostImages` (`postId?`, `size` 1–100, default 30; the caller's uploads and
  the post's images, newest first). New error code `POST_IMAGE_ALT_MISSING` (409).
- Tests: `BodyImagesTest`, `PostImagesTest` (upload, alt rules, GIF and text `IMAGE_INVALID`, quota, a failed insert
  removes the file, the list and its `404`), `ImageSweepTest` (batches, files), `ManagePostsTest` (foreign body images,
  attach, cover row, alt on a Published edit), `ContentDataExporterTest`; `PostImagesIT` (PNG upload, JPEG with GPS EXIF
  comes out clean, `IMAGE_INVALID`, `IMAGE_TOO_LARGE`, `QUOTA_EXCEEDED` through the site setting, alt too long,
  Moderator `403 FORBIDDEN`, Author without `mfa` `403 MFA_REQUIRED`, anonymous `401`; the list with another Author's
  post `404` and size 101 `400`; body and cover rules and `post_id`; the alt check at submit, approve and a Published
  edit; the sweep keeps recent, body, cover and revision images and removes an old orphan with its file, and a second
  run changes nothing; the export); `PostsIT`'s cover test now needs the image row.
- C frontend: `shared/richtext/images.ts` (type and 10 MB check, alt count, `mediaUrl`); `RichTextEditor` takes an
  optional `uploadImage`: an Image tool (file picker), paste and drop of image files, a progress bar, the server's
  mapped message on a refusal, the inserted image's alt asked at once (`AltTextDialog`, react-hook-form + zod), an "Edit
  image alt text" tool for a selected image, a red outline on an image without alt, and the line "Images are public:
  never upload private material"; the `post` variant drops any `<img>` that is not a post image. `PostEditorPage` passes
  the uploader (only with `POST_IMAGE_UPLOAD`) and shows `CoverPicker` (preview, choose, remove; a dialog with the
  recent images, an upload and the cover's alt text). `PostWorkflowActions` disables "Submit for review" with a message
  while the saved body has an image without alt. Hooks `useUploadPostImage` (upload progress), `useRecentPostImages`
  with keys `postsKeys.images|imageList`; `errorMessages.ts` has `POST_IMAGE_ALT_MISSING`.
- Verified 2026-12-11 on the Linux cloud machine with Docker: `./mvnw -B clean verify -Dmodule=content` (114 unit, 72 IT,
  coverage gate green), `spotless:check`, `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`
  (460), `build` with the bundle check green.

Deviations:

- One endpoint more than §2: `GET /api/v1/posts/images` (`listRecentPostImages`, `POST_IMAGE_UPLOAD`) feeds the cover
  picker's "the post's and the author's recent uploads" (§6); no other read lists uploads.
- `alt` is a form field (a request parameter) next to the multipart `file`, so the generated type lists it as a query
  parameter; the frontend sends it in the form.
- The sweep also keeps images a Site page body refers to (`site_pages.body_html`, same schema): a Site page could hold a
  post image's address and must not lose it. The upload tool is offered only on the post editor (the Site page editor
  passes no uploader).
- A body image refers to a row by its URL (`/media/` plus the key without `public/`); `post_id` is set only where it is
  still NULL, so an image placed in a second post keeps its first post (the sweep reads bodies, not `post_id`).
- The cover's existence is checked against the `post_images` row, not the file system (one indexed read; the sweep
  deletes row and file together).
- The quota is counted without a lock: two concurrent uploads of one Author may pass a nearly full quota together; the
  overshoot is at most one image (10 MB).
- The "older than a day" of §3 follows decision 47: 7 days.
