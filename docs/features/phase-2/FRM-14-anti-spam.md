# FRM-14 — Anti-spam

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Done |
| Depends on | FRM-12, ADM-05 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-14 |

Slices: A forum · C frontend

## 1. Goal

New Members cannot flood the forum: posting limits, link, image and video limits follow the trust level, a new Member's post with a link
waits for a Moderator, bots are caught by a honeypot and, when configured, a captcha.

## 2. API

No new write path for threads and replies: FRM-03's `POST /api/v1/forum/threads` and FRM-04's reply endpoint gain the checks and the optional request fields `website` (honeypot) and `captchaToken`.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/forum/images` (`uploadForumImage`) | `FORUM_PARTICIPATE`, trust level ≥ 1 | multipart `file` | `201 {key, url}` (`/media/forum/…`) | `400 IMAGE_INVALID`, `403 IMAGES_NOT_ALLOWED`, `403 MEMBER_MUTED`, `413 IMAGE_TOO_LARGE`, `409 QUOTA_EXCEEDED`, `429 RATE_LIMITED` |
| POST | `/api/v1/admin/moderation/pending/{targetType}/{targetId}/approve` (`approvePendingPost`) | `FORUM_MODERATE` | — | `204` | `403`, `404`, `409 NOT_PENDING` |
| POST | `/api/v1/admin/moderation/pending/{targetType}/{targetId}/reject` (`rejectPendingPost`) | `FORUM_MODERATE` | — | `204` | `403`, `404`, `409 NOT_PENDING` |

Create errors added: `429 RATE_LIMITED` (with `Retry-After`), `400 LINK_LIMIT_EXCEEDED`, `400 IMAGES_NOT_ALLOWED`, `400 VIDEO_NOT_ALLOWED`, `400 CAPTCHA_FAILED`. `targetType` is `THREAD` or `REPLY`.

## 3. Rules and acceptance criteria

- [x] ADR 0012: rate limits by trust level, link and image limits, honeypot, captcha port (no-op), a trust-level-0 post with a link goes to the moderation queue before it is visible
- [x] Limits per level come from `admin.facade.SiteSettings` (threads and replies per 24 hours, links per post, images allowed, video allowed), defaults of ADR 0012: level 0 3 threads and 20 replies a day, 2 links, no images, no video; level 1 5 links, images; level 2 and 3 no link limit, video allowed. Counting is by query over the Member's own threads and replies of the last 24 hours (plan decision 22); the limit refuses before anything is stored with `429` and `Retry-After` until the oldest counted post leaves the window (derived)
- [x] Links, images and videos are counted in the sanitized body (`a[href]`, `img`, `[data-youtube-id]`); over the limit → `400 LINK_LIMIT_EXCEEDED`, `IMAGES_NOT_ALLOWED`, `VIDEO_NOT_ALLOWED`; a Member holding `FORUM_MODERATE` is exempt from all limits (derived)
- [x] Level 0 with one or two links: the thread or reply is stored `PENDING_APPROVAL`; the author sees it with a "waiting for a Moderator" marker, nobody else does (`404` for others), it appears in no list, count, search, sitemap or RSS and does not change `reply_count` or `last_reply_at`; no `forum.reply.created` or `forum.member.mentioned` is published until approval (derived)
- [x] Approve sets `VISIBLE` in one conditional `UPDATE … WHERE status = 'PENDING_APPROVAL'`, updates the counters and publishes the events FRM-04, FRM-10 and FRM-05 would have published (recipients computed then); reject soft-deletes it; both audited; a second call → `409 NOT_PENDING` (derived)
- [x] Pending items join FRM-12's queue (`kind: PENDING_APPROVAL`, oldest first, with the author's handle and the post's snippet) through the same list endpoint (derived)
- [x] Honeypot `website` filled: the same success response as a real create (`201`, plausible body), nothing stored, no event, no audit; the limit counter is not touched (ADR 0012) (derived)
- [x] `CaptchaVerifier.verify(captchaToken, clientIp)` runs on thread and reply creation; the no-op adapter passes, a stub returning false → `400 CAPTCHA_FAILED` (derived)
- [x] Forum image upload: only trust level ≥ 1 (`MemberDirectory`), prefix `public/forum/`, `ImageProcessor` re-encodes (ADR 0010), at most 10 MB, quota 50 MB per Member (from `SiteSettings`; used = the Member's `forum.images.bytes`), checked before the write with `QuotaGuard`; at most 20 uploads an hour per Member from their own rows (derived)
- [x] An image in a body must be one the Member uploaded (`/media/forum/…` key present in `forum.images` with their id), no remote image addresses (derived)
- [x] Subscriber `forum.ban-pending-posts` on `identity.user.banned` (plan decision 34): the Member's `PENDING_APPROVAL` threads and replies become `HIDDEN` and leave the queue; delivering the event twice changes nothing
- [x] (hand-over from FRM-12) the queue list and item shape carry `kind`; a test makes a pending post, finds it in the queue, approves it and sees the thread visible and `forum.reply.created` published once
- [x] (hand-over from ADM-05) every limit is read through `SiteSettings`, never a constant: a test changes a setting and the next post follows the new value (the cache is evicted on change)

## 4. Data and events

Migration `V202612121800__forum_images.sql`: `images` (S): `user_id`, `file_key VARCHAR(200)` unique, `bytes BIGINT`, `width`, `height`; index (`user_id`); not in DATABASE §6 yet, add it (the quota needs a record). No other table:
the daily counts read `threads` and `replies` by `author_id` and `created_at`. Subscribes `identity.user.banned` (`forum.ban-pending-posts`). Publishes nothing new; delays `forum.reply.created` and `forum.member.mentioned` until approval. Audit `thread.approved`, `reply.approved`, `thread.rejected`, `reply.rejected`.

## 5. Security

Limits and the pending rule are enforced in the application service, not the client; the trust level is read from identity on each write (no copy, plan decision 11). Uploads: only through `FileStorage` with the key prefix, re-encoded, size and quota checked (ADR 0010). The honeypot and captcha answers
reveal nothing. Pending content is invisible to everyone but its author and staff. Links in member content get `rel="nofollow ugc"` (ADR 0009). No personal data in logs.

## 6. Frontend

`features/forum` (public chunk for the notice, editor chunk for the button): the composer shows the image button only for trust level ≥ 1 (the profile's level from the session user), a hint of the remaining links for level 0, and after posting the "Your post is waiting for a Moderator" notice;
the author's thread and reply views show the marker. The composer never renders the `website` field to people (hidden, `tabindex=-1`, `aria-hidden`). Pending items show in `/admin/moderation` (FRM-12's table) with Approve and Reject buttons. Tests for the button by level and the notice.

## 7. Result

Slices A (forum) and C (frontend) built.

**Slice A — forum.** Migration `V202612121800__forum_images.sql` (`forum.images`; indexes `images_user_idx`,
`threads_author_created_idx`, `replies_author_created_idx`, `replies_pending_idx`). Package `forum.antispam`: domain
`PostMedia` (counts `a[href]`, `img`, `[data-youtube-id]` in the sanitized body, collects the `/media/forum/…` keys) and
`PostingRules` (limits of one trust level, the pending rule, `Retry-After`); application `PostingGuard` (captcha, daily
limit, media limits, own images, pending rule; every limit read from `SiteSettings` on each call), `PendingPosts`
(`approvePendingPost` / `rejectPendingPost`, audited), `HidePendingPosts`, `ForumImages.uploadForumImage`
(`FileStorage`, `ImageProcessor`, `QuotaGuard`, 20 an hour); `JdbcPostingStore`, `JdbcForumImageStore`,
`BanPendingPostsSubscriber` (`forum.ban-pending-posts`); controllers `PendingPostController` and `ForumImageController`.
`ManageThreads.startThread` / `ManageReplies.postReply` take `PostSignals` (`website`, `captchaToken`), run the guard
and store a level-0 post with a link as `PENDING_APPROVAL` (`Thread.holdForApproval`, `Reply.holdForApproval`); a
pending reply changes no counter and publishes nothing. `ThreadView`, `ReplyView` and `StartedThread` gain `pending`;
`ReadThreads` / `ReadReplies` show the author their own pending posts. FRM-12's queue (`JdbcReportStore`) unions the
pending threads and replies as `kind PENDING_APPROVAL`; the item detail answers for a pending post without reports.

**Slice C — frontend.** `features/forum`: `antiSpam.ts` (link count, image and hint rules, the notice),
`useComposerAids` (trust level from `GET /api/v1/me`), `useUploadForumImage`, the `Honeypot` field in the thread and
reply composers, the image button from level 1, the remaining-links hint at level 0, the "Your post is waiting for a
Moderator" notice after a pending reply and the "Waiting for a Moderator" marker on the author's pending thread and
replies (pending replies show no actions). `features/admin/moderation`: `useDecidePendingPost`,
`PendingDecisionButtons` in the queue's rows and the drawer (`FORUM_MODERATE`), the "Waiting for approval" tag. Four
lines in `errorMessages.ts` (`LINK_LIMIT_EXCEEDED`, `IMAGES_NOT_ALLOWED`, `VIDEO_NOT_ALLOWED`, `NOT_PENDING`).

**Checks** (Testcontainers PostgreSQL): `./mvnw -B clean verify -Dmodule=forum` 253 unit + 158 IT green (new
`PostMediaTest`, `PostingRulesTest`, `PostingGuardTest`, `AntiSpamIT` 13: limits by level and by a changed setting,
honeypot, the pending flow through the queue with `forum.reply.created` published once, reject, the refusals, the ban
subscriber delivered twice, uploads and their refusals); `spotless:check` clean; `sh scripts/gen-api.sh` regenerated
`api.ts`. Frontend `format:check`, `lint`, `typecheck`, `test` (116 files, 661 tests) and `build` (bundle check ok).

**Deviations and decisions**

1. New code lives in `forum.antispam` (the spec names no package); shared forum files changed only where the checks,
   the `pending` flag and the author's view of a pending post plug in.
2. The daily counts include the author's deleted posts, so deleting does not give back budget; two author indexes added.
3. A pending thread is readable by its author only; Moderators read it through the queue's item detail (FRM-08's
   moderator read of the thread page still leaves pending threads out). An author cannot edit or delete a pending
   reply (`404`); a pending thread can be edited.
4. Media limits and the own-image rule also apply to edits (Moderators exempt); the daily limit and the pending rule do
   not, so a level-0 edit that adds a link is not held (follow-up).
5. The captcha also runs for Moderators; the honeypot is answered after the request's validation and before the
   captcha; a honeypot thread consumes one thread number (no row) so its answer looks real.
6. `IMAGES_NOT_ALLOWED` is `400` on a post and `403` on an upload (one code, two statuses, as `LOGIN_MFA_CODE_INVALID`).
7. A pending item in the queue has `reportCount` 0, no reasons and `firstReportedAt` = when it was posted; a pending post
   that is also reported shows as two items. Approving a reply sets the thread's `last_reply_at` to the approval time;
   `forum.reply.created` is published only while the thread is visible.
8. The composer's hints use ADR 0012's defaults as constants (no endpoint exposes the limits to members); the server
   enforces the configured values.
9. The image button shows in the new-thread and reply composers, not yet in the edit dialogs.

**Integration notes** (brought onto the forum group branch over FRM-02, FRM-05, FRM-06, FRM-09, FRM-10, FRM-15,
CMS-09, CMS-11 and OPS-12)

- Request and view records keep both sides' fields: `StartThreadRequest` has `tagIds`, `website` and `captchaToken`;
  `ThreadView` has `reactions`, `tags`, `firstUnread` and `pending`; `ReplyView` has `reactions` and `pending`.
  `ManageThreads.startThread` takes the Tags and then the `PostSignals`; the public reads keep FRM-06's argument order
  (`viewerId`, then `moderator`), and the signed-in viewer is also the one whose pending posts are shown.
- Posting a pending Thread or Reply now skips everything that tells others or moves the author's state: FRM-10's
  Auto-watch, FRM-05's Mention step (`forum.mentions`, `forum.member.mentioned`) and FRM-15's Read position. Editing a
  pending Thread records no Mention either. `PendingPosts.approvePendingPost` runs them at the approval: the author's
  Auto-watch, the Mention step on the stored body (handles looked up again, so the recipients are computed then), the
  mentioned Members taken out of `forum.reply.created`'s watchers, and the author's Read position (`threadStarted` at the
  approval for a Thread, `replyPosted` for a Reply). The Reply's Mention event and `forum.reply.created` still go out
  only while its Thread is visible.
- A Mention's profile link (`a[data-mention]`, written by the server) is not counted as a link (`PostMedia`, and the
  composer's `linksIn`), so a trust-level-0 Member who mentions someone without a link is not held for approval.
- `forum.images` joins the data export (`images`: public address, bytes, width, height, upload time, oldest first,
  through `ForumImageExport`) and `ForumMemberErasure` deletes the Member's rows; the files stay, as the kept posts show
  them.
- The newer public reads already keep to visible posts (Tags list and counts, the Tag filter, CMS-09 and FRM-11 search,
  the CMS-11 sitemap, OPS-12's `ThreadDirectory`, the FRM-06 top sort, FRM-15's unread counts and first Unread); the
  edit history (FRM-09) now shows a pending post's revisions to its author only, as the Thread page does.
- Tests added: `AntiSpamIT` (approval runs the deferred steps once for a Reply and a Thread, a mention alone is not
  held, a pending Thread and Reply stay out of the reads above, images exported and erased with the account deletion
  delivered twice), `PostMediaTest`, `ForumDataExporterTest`, `antiSpam.test.ts`; `TagsIT` raises its author to trust
  level 3 for its four threads, as `ThreadsIT` does.

**Follow-ups**

- A level-0 edit that adds a link could be held for approval; the image button in the edit dialogs.
