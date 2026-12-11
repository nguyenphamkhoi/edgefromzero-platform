# CMS-15 — Draft preview

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Done |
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

- [x] A preview link with a single-use-per-revision token (7 days) shows a draft to anyone holding it, with `noindex`
- [x] Decision 26: one token per revision, valid 7 days, reusable until then, shows that revision only (later edits of the post do not change what the link shows); issuing a new link for a post deletes its earlier links, which then answer `404` (derived)
- [x] (hand-over from CMS-03) issuing pins the post's current content: when the newest revision (`PostRevisions.latestNumber`) has the same title, excerpt and body, its number is used; otherwise a revision with reason `PREVIEW` is written first, in the same transaction, so a never-submitted draft can be previewed; the reason exists in CMS-03's check already (plan decision 45), and `lastPublished` never returns a `PREVIEW` revision (derived)
- [x] The token is 256 random bits; only its SHA-256 (`CHAR(64)`) is stored; the raw token is returned once and never logged or put in an event (ARCHITECTURE §7.1) (derived)
- [x] The public answer works for a post in any state, including `DRAFT`, `IN_REVIEW` and `UNPUBLISHED`, and exposes only the pinned revision's title, excerpt and body (a revision holds only these three; kind, error text, topics, cover, YouTube id and repo tag are the post's current values); author through `MemberDirectory`; no email, no internal ids besides `revisionNumber` (derived)
- [x] The three headers above are set on both outcomes; an expired, unknown, replaced and malformed-but-well-sized token give the same `404` body (derived)
- [x] Issuing is audited as `post.preview-shared` (target `post`, `after {revisionNumber, expiresAt}`, no token) (derived)
- [x] The expiry uses the injected `Clock`; expired rows are removed when a new link is issued for the post (derived)
- [x] Tests: issue success and the stored hash, read success, the same token read twice, a token after a newer one was issued → `404`, expired (clock moved 7 days) → `404`, edit after issue does not change the answer, another Author's post → `404` on issue, Moderator → `403`, headers present, a `<script>` in a body comes out sanitized (derived)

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

Slices A (content) and C (frontend) done.

- A content: migration `V202612121400__content_preview_tokens.sql` (`content.preview_tokens`: `token_hash CHAR(64)`
  primary key with `preview_tokens_hash_chk`, `post_id`, `revision_number`, `expires_at`, `created_at`,
  `preview_tokens_expiry_chk`, `preview_tokens_post_fk`, `preview_tokens_revision_fk` to (`post_id`, `number`) of
  `post_revisions`, index `preview_tokens_post_idx`). Package `content.preview`: domain `PreviewToken` (32 random bytes,
  base64url 43 characters, SHA-256 hex, 7 days, `toString` hides the raw value); application `SharePostPreview`
  (`sharePostPreview`, `POST_WRITE`, own post or `POST_PUBLISH`, else `404`: locks the post row, pins the newest Revision
  when its title, Excerpt and body equal the post's (CMS-03's `PostRevisions.latestNumber` and `find`), otherwise appends
  a `PREVIEW` Revision through `PostRevisionStore.append`, deletes every earlier token of the post, audits
  `post.preview-shared` with `after {revisionNumber, expiresAt}`), `ReadPostPreview` (`readPostPreview`, public: one
  lookup by hash with `expires_at > Clock`, the pinned Revision's title, Excerpt and body, the post's current Kind, Error
  text, Topics, Cover, YouTube id and Repo tag, the Author through `MemberDirectory`), `PreviewErrorCode`
  (`PREVIEW_NOT_FOUND`), `PreviewTokenStore`, records `PreviewActor`, `PreviewLink` (hides its URL in `toString`),
  `PostPreview`; `JdbcPreviewTokenStore`; `PostPreviewController` (`sharePostPreview` `201` with `Cache-Control:
  no-store`; `readPostPreview` sets `X-Robots-Tag`, `Cache-Control: no-store` and `Referrer-Policy: no-referrer` before
  the read, so `200`, `400` and `404` carry them). `ReadPublicPosts.repoUrl` made public for the preview's Repo link.
  MFA is the existing `MfaRequiredFilter` (staff token with `mfa: false` → `403 MFA_REQUIRED`).
  Tests: `PostPreviewsTest` (8: PREVIEW Revision and audit, reuse of an equal newest Revision and the replaced token,
  a new Revision after an edit, another Author's / unknown post `404` and a Publisher's any post, the answer's fields
  after a later edit, no Author, expiry at exactly 7 days, unknown and well-sized malformed `404`, wrong length `400`,
  token randomness), `PostPreviewsIT` (10: `201` with the fragment URL and only the hash stored, the audit outbox row
  without token or hash, In review reuses the `SUBMIT` Revision, a `PREVIEW` Revision after unpublish + edit is never
  `lastPublished`, another Author's post and an unknown post `404`, Moderator `403`, guest `401`, `mfa: false` `403`,
  bad id `400`, read twice with the three headers and no `<script>`, email or id, an edit after issue changes nothing,
  replaced / unknown / well-sized malformed give the same `404` body with the headers, expired with the clock moved 7
  days and a new link deleting the expired row, `400` for a short token and a missing one, Draft → In review →
  Unpublished all readable).
- C frontend: `features/admin/posts` gains `useSharePostPreview` (reloads the Revisions), the `PreviewLink` alias and
  `SharePreviewButton` (behind `POST_WRITE`, on `PostEditorPage` above the workflow actions, also for a post in review):
  the dialog warns about unsaved changes (the form reports `isDirty` through `onDirtyChange`), says a new link replaces
  earlier ones, and after "Create link" shows the URL (read-only field, "Copy link"), the revision number and the
  expiry. New `features/preview` (`usePostPreview` with `previewKeys`, `gcTime: 0`; `PreviewPage` at `/preview` in the
  public chunk): reads the token from `location.hash`, posts it, renders under the banner "Preview of revision n, not
  published" with the Post page's pieces (`TopicLinks`, `TableOfContents`, `PostBody`, `RepoTagLink`; no view ping,
  subscribe form or discussion), sets `<meta name="robots" content="noindex, nofollow">` while mounted, `usePageTitle`,
  and shows "This preview link is not valid" on `404`, `400` or a missing token. One line in `errorMessages.ts`
  (`PREVIEW_NOT_FOUND`). Tests: `PreviewPage` (6), `SharePreviewButton` (5).
- Deviations: the answer gives `coverUrl` (the public URL of the Cover key, as `PublicPost` does) instead of `coverKey`,
  and adds `displayTitle` and `repoUrl`, so the page renders like the Post page; the token's length (43) is checked by
  the application method instead of Bean Validation, so a `400` carries the three headers too (the request record keeps
  `@NotNull @Size(43)` for the OpenAPI document); a well-sized value of any characters is looked up and answers `404`.
  "The same view component as CMS-12": the post page has no single view component, so `PreviewPage` composes CMS-12's
  pieces instead of refactoring `PostPage` (CMS-14 changes it in the same wave). The fragment stays in the address bar
  (the link is reusable, so a reload works); it still never reaches a server. The issue time is truncated to
  microseconds so the answer's `expiresAt` equals the stored one. A `PREVIEW` Revision's `created_at` is the issue time.
- Docs to apply (orchestrator; a shared row): ARCHITECTURE §6.4 `<module>.audit.recorded` gains "CMS-15 adds
  `post.preview-shared` as `content.audit.recorded` (actor = the Author or Administrator, target `post`/id,
  `after {revisionNumber, expiresAt}`, no token)". DATABASE `preview_tokens` row updated here.
- Checks: `./mvnw clean verify -Dmodule=content` (267 unit, 163 integration tests), `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (586), `build` with the bundle check green.
