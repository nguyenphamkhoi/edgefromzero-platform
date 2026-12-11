# CMS-15 — Draft preview

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Planned |
| Depends on | CMS-03, CMS-12 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-15 |

Slices: A content · C frontend

## 1. Goal

An Author or an Administrator shares a Preview link; anyone holding it sees one Revision of the Post for 7 days, hidden from
search engines, without logging in.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/posts/{id}/preview-links` | `POST_WRITE`, own post (`POST_PUBLISH` holders: any), `mfa: true` | — | `201 {url, revisionNumber, expiresAt}`; `url` = `APP_PUBLIC_URL/preview#token=<raw>`, shown once | `403`, `404` |
| POST | `/api/v1/public/preview` | public | `{token}` (the fragment value, 43 characters of base64url) | `200 {title, excerpt, kind, errorText, bodyHtml, topics, coverKey, coverAlt, youtubeId, repoRef, author, revisionNumber, revisionCreatedAt, expiresAt}` with `X-Robots-Tag: noindex, nofollow`, `Cache-Control: no-store`, `Referrer-Policy: no-referrer` | `400 VALIDATION_FAILED` (malformed), `404 PREVIEW_NOT_FOUND` (unknown, expired or replaced: one answer) |

Controller methods `sharePostPreview`, `readPostPreview`. The token travels in a POST body, never in a URL or a log (ADR 0026).

## 3. Rules and acceptance criteria

- [ ] A preview link with a single-use-per-revision token (7 days) shows a draft to anyone holding it, with `noindex`
- [ ] Decision 26: one token per revision, valid 7 days, reusable until then, shows that revision only (later edits of the post do not change what the link shows); issuing a new link for a post deletes its earlier links, which then answer `404` (derived)
- [ ] (hand-over from CMS-03) issuing pins the post's current content: when the newest revision (`PostRevisions.latestNumber`) has the same title, excerpt and body, its number is used; otherwise a revision with reason `PREVIEW` is written first, in the same transaction, so a never-submitted draft can be previewed; the reason exists in CMS-03's check already (plan decision 45), and `lastPublished` never returns a `PREVIEW` revision (derived)
- [ ] The token is 256 random bits; only its SHA-256 (`CHAR(64)`) is stored; the raw token is returned once and never logged or put in an event (ARCHITECTURE §7.1) (derived)
- [ ] The public answer works for a post in any state, including `DRAFT`, `IN_REVIEW` and `UNPUBLISHED`, and exposes only the pinned revision's title, excerpt and body (a revision holds only these three; kind, error text, topics, cover, YouTube id and repo tag are the post's current values); author through `MemberDirectory`; no email, no internal ids besides `revisionNumber` (derived)
- [ ] The three headers above are set on both outcomes; an expired, unknown, replaced and malformed-but-well-sized token give the same `404` body (derived)
- [ ] Issuing is audited as `post.preview-shared` (target `post`, `after {revisionNumber, expiresAt}`, no token) (derived)
- [ ] The expiry uses the injected `Clock`; expired rows are removed when a new link is issued for the post (derived)
- [ ] Tests: issue success and the stored hash, read success, the same token read twice, a token after a newer one was issued → `404`, expired (clock moved 7 days) → `404`, edit after issue does not change the answer, another Author's post → `404` on issue, Moderator → `403`, headers present, a `<script>` in a body comes out sanitized (derived)

## 4. Data and events

Migration `backend/src/main/resources/db/migration/content/V202612121400__content_preview_tokens.sql`: `content.preview_tokens`
(`token_hash CHAR(64)` primary key, `post_id` foreign key with index, `revision_number`, `expires_at`, `created_at`;
foreign key (`post_id`, `revision_number`) to `post_revisions`). `post_revisions_reason_chk` already allows `PREVIEW`
(CMS-03, plan decision 45), so no change of it here. No event. Audit `post.preview-shared`. No personal data of its own.

## 5. Security

Possession of the token is the access; 256 bits make guessing pointless and the general request limiter (ADR 0006) covers
bursts. The page is a staff-controlled disclosure of unpublished work: the link is shown only to its issuer, shows one
revision, expires, and can be replaced to cut off earlier holders. `noindex` by header and by the page's meta tag; the
fragment keeps the token out of server logs and `Referer`.

## 6. Frontend

`admin` chunk: a "Share preview" button on `PostEditorPage` (after saving; unsaved changes are warned about) opens a dialog
with the link, a copy button, the expiry and the revision number, and the note that a new link replaces earlier ones. `public`
chunk (no editor import): `/preview` (`PreviewPage`) reads `location.hash`, posts the token, renders the post with the same
view component as CMS-12 (no view ping, no subscribe form, no discussion) under a banner "Preview of revision n, not
published", sets `<meta name="robots" content="noindex, nofollow">` while mounted, uses `usePageTitle`, and shows a plain
"This preview link is not valid" page on `404`.

## 7. Result
