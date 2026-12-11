# FRM-14 — Anti-spam

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Planned |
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

- [ ] ADR 0012: rate limits by trust level, link and image limits, honeypot, captcha port (no-op), a trust-level-0 post with a link goes to the moderation queue before it is visible
- [ ] Limits per level come from `admin.facade.SiteSettings` (threads and replies per 24 hours, links per post, images allowed, video allowed), defaults of ADR 0012: level 0 3 threads and 20 replies a day, 2 links, no images, no video; level 1 5 links, images; level 2 and 3 no link limit, video allowed. Counting is by query over the Member's own threads and replies of the last 24 hours (plan decision 22); the limit refuses before anything is stored with `429` and `Retry-After` until the oldest counted post leaves the window (derived)
- [ ] Links, images and videos are counted in the sanitized body (`a[href]`, `img`, `[data-youtube-id]`); over the limit → `400 LINK_LIMIT_EXCEEDED`, `IMAGES_NOT_ALLOWED`, `VIDEO_NOT_ALLOWED`; a Member holding `FORUM_MODERATE` is exempt from all limits (derived)
- [ ] Level 0 with one or two links: the thread or reply is stored `PENDING_APPROVAL`; the author sees it with a "waiting for a Moderator" marker, nobody else does (`404` for others), it appears in no list, count, search, sitemap or RSS and does not change `reply_count` or `last_reply_at`; no `forum.reply.created` or `forum.member.mentioned` is published until approval (derived)
- [ ] Approve sets `VISIBLE` in one conditional `UPDATE … WHERE status = 'PENDING_APPROVAL'`, updates the counters and publishes the events FRM-04, FRM-10 and FRM-05 would have published (recipients computed then); reject soft-deletes it; both audited; a second call → `409 NOT_PENDING` (derived)
- [ ] Pending items join FRM-12's queue (`kind: PENDING_APPROVAL`, oldest first, with the author's handle and the post's snippet) through the same list endpoint (derived)
- [ ] Honeypot `website` filled: the same success response as a real create (`201`, plausible body), nothing stored, no event, no audit; the limit counter is not touched (ADR 0012) (derived)
- [ ] `CaptchaVerifier.verify(captchaToken, clientIp)` runs on thread and reply creation; the no-op adapter passes, a stub returning false → `400 CAPTCHA_FAILED` (derived)
- [ ] Forum image upload: only trust level ≥ 1 (`MemberDirectory`), prefix `public/forum/`, `ImageProcessor` re-encodes (ADR 0010), at most 10 MB, quota 50 MB per Member (from `SiteSettings`; used = the Member's `forum.images.bytes`), checked before the write with `QuotaGuard`; at most 20 uploads an hour per Member from their own rows (derived)
- [ ] An image in a body must be one the Member uploaded (`/media/forum/…` key present in `forum.images` with their id), no remote image addresses (derived)
- [ ] Subscriber `forum.ban-pending-posts` on `identity.user.banned` (plan decision 34): the Member's `PENDING_APPROVAL` threads and replies become `HIDDEN` and leave the queue; delivering the event twice changes nothing
- [ ] (hand-over from FRM-12) the queue list and item shape carry `kind`; a test makes a pending post, finds it in the queue, approves it and sees the thread visible and `forum.reply.created` published once
- [ ] (hand-over from ADM-05) every limit is read through `SiteSettings`, never a constant: a test changes a setting and the next post follows the new value (the cache is evicted on change)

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
