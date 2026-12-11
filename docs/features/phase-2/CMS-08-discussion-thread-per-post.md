# CMS-08 — Discussion thread per post

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum + content (+ frontend) |
| Status | Planned |
| Depends on | CMS-06, CMS-12, FRM-04, FRM-08, FRM-10 (wave 6, plan decision 39) |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-08 |

Slices: B forum · A content · C frontend

## 1. Goal

Every published post gets one Discussion thread in the system category "Blog discussions"; readers see its latest Replies and
a link on the post page, and the thread follows the post (locked while unpublished, relinked when the slug changes).

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/posts/{slug}/discussion` (`viewPostDiscussion`) | public | — | `200 {thread: null}` while the thread is not created yet, or `{thread: {number, slug, url, replyCount, locked, latestReplies: [{number, author: {handle, displayName, avatarUrl}, excerpt, createdAt}]}}` (the three latest visible Replies, oldest of them first; `excerpt` is plain text of at most 200 characters) | `404 NOT_FOUND` (unknown, Draft, Scheduled or Unpublished post, or an old slug) |

No forum endpoint is added: the thread is read and written through CMS-08's subscriber and FRM-03/FRM-04 pages.

## 3. Rules and acceptance criteria

- [ ] `content.post.published` creates one thread in the system category "Blog discussions" (title = post title, first post = excerpt + link), once per post; the post page shows the thread's latest replies and a link; unpublishing locks it; a slug change updates the link
- [ ] Forum subscriber `forum.post-discussion` (patterns `content.post.published`, `content.post.unpublished`, `content.post.slug-changed`); inbox check first; delivering one event twice, or two events for one post at once, leaves one thread (`threads_post_uq`; a unique violation is read as "already created") (derived)
- [ ] Created thread: category `BLOG_DISCUSSIONS` through `CategoryStore.systemCategory`, `author_id` NULL (shown as the site), `post_id` set, status `VISIBLE`, slug from the title, first post HTML built in code (excerpt as text plus a link `/posts/<slug>/`) and passed through the FORUM sanitizer policy; the post's title and excerpt are read through `content.facade.PostDirectory`, never carried in the event (derived)
- [ ] The system thread skips the member limits of FRM-03 (title 10–120, mute, trust level): a post titled "Q3 review" still gets its thread (derived)
- [ ] `content.post.unpublished` locks the thread through FRM-08's lock operation with the system actor (audit `thread.locked`, actor `system`); a later `content.post.published` for the same post unlocks it and relinks, and creates no second thread (derived, plan decision 18)
- [ ] `content.post.slug-changed` rewrites the first post's link to `/posts/<newSlug>/` and records no revision; replays are no-ops (derived)
- [ ] The discussion endpoint lists visible Replies only: hidden, pending-approval and deleted-placeholder Replies are left out, and a hidden thread answers `{thread: null}` (derived)
- [ ] The three Reply authors are read with one `MemberDirectory.find(Set<UUID>)` call; a deleted member shows as "Deleted member" (derived, B4)
- [ ] (hand-over from CMS-06) the `content.post.slug-changed` event is handled with `oldSlug`/`newSlug`
- [ ] (hand-over from FRM-08) the lock (and unlock) operation is callable by the subscriber without a permission check, and is audited
- [ ] (hand-over from FRM-01) `CategoryStore.systemCategory(BLOG_DISCUSSIONS)` returns the undeletable category
- [ ] (hand-over from FRM-10) creating the thread makes the post's author Watching through `Subscriptions.watch(userId, threadId)` in the same transaction (plan decision 18); a post whose author was deleted (`authorId` null) gets no row; a later publication does not add a second row or override a level the author chose; test: the author is in `recipientIds` of the first reply
- [ ] (hand-over from CMS-02) `PostDirectory`'s record carries `authorId`, `title` and `excerpt` (plan decision 40); nothing is added to it here
- [ ] Tests: subscriber unit and integration tests (create, replay, publish after unpublish, slug change, post with a short title, lock and unlock, system category missing is a dead letter not a silent skip); endpoint tests (no thread yet, three latest of five, a hidden Reply left out, Draft slug `404`, locked flag); a two-thread race on one `post.published` delivery

## 4. Data and events

Subscribes to `content.post.published`, `content.post.unpublished`, `content.post.slug-changed` (ARCHITECTURE §6.4); publishes
none. Schema `forum`: writes `threads` (`post_id`, `locked`, `first_body_html`, `first_body_text`); reads `replies`,
`categories`. No migration expected: `threads.post_id` and `threads_post_uq` are FRM-03's. If FRM-03 left them out, this
feature adds them in `forum/V202612120300__forum_threads_post_link.sql` (prefix `V2026121203`, wave 6). Writes
`subscriptions` only through FRM-10's `Subscriptions.watch`. Content reads the forum only
through `forum.facade.ThreadDirectory.discussionOf(postId)` (added here: number, slug, reply count, locked, latest Replies
with author ids and plain text).

## 5. Security

The endpoint is public and shows only visible thread data and Reply text as plain text; author data comes from
`MemberDirectory`. Hidden or locked state is never bypassed. The event payloads carry ids and slugs only. Lock and relink
are audited (`thread.locked`/`thread.unlocked`, actor `system`).

## 6. Frontend

`public` chunk, in `features/blog`: `DiscussionPanel` in the slot CMS-12 leaves on `PostPage`: the latest Replies (avatar,
display name, excerpt, relative time), "Join the discussion (n replies)" linking to `/forum/t/<number>/<slug>`, a "Discussion
closed" note when locked, "Discussion opens shortly" when `thread` is null. Fetched after the article renders (one query,
no layout shift). The composer stays on the thread page (`forum-write` chunk); nothing of it loads here.

## 7. Result
