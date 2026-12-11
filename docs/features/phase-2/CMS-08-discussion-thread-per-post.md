# CMS-08 — Discussion thread per post

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum + content (+ frontend) |
| Status | Done |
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

- [x] `content.post.published` creates one thread in the system category "Blog discussions" (title = post title, first post = excerpt + link), once per post; the post page shows the thread's latest replies and a link; unpublishing locks it; a slug change updates the link
- [x] Forum subscriber `forum.post-discussion` (patterns `content.post.published`, `content.post.unpublished`, `content.post.slug-changed`); inbox check first; delivering one event twice, or two events for one post at once, leaves one thread (`threads_post_uq`; a unique violation is read as "already created") (derived)
- [x] Created thread: category `BLOG_DISCUSSIONS` through `CategoryStore.systemCategory`, `author_id` NULL (shown as the site), `post_id` set, status `VISIBLE`, slug from the title, first post HTML built in code (excerpt as text plus a link `/posts/<slug>/`) and passed through the FORUM sanitizer policy; the post's title and excerpt are read through `content.facade.PostDirectory`, never carried in the event (derived)
- [x] The system thread skips the member limits of FRM-03 (title 10–120, mute, trust level): a post titled "Q3 review" still gets its thread (derived)
- [x] `content.post.unpublished` locks the thread through FRM-08's lock operation with the system actor (audit `thread.locked`, actor `system`); a later `content.post.published` for the same post unlocks it and relinks, and creates no second thread (derived, plan decision 18)
- [x] `content.post.slug-changed` rewrites the first post's link to `/posts/<newSlug>/` and records no revision; replays are no-ops (derived)
- [x] The discussion endpoint lists visible Replies only: hidden, pending-approval and deleted-placeholder Replies are left out, and a hidden thread answers `{thread: null}` (derived)
- [x] The three Reply authors are read with one `MemberDirectory.find(Set<UUID>)` call; a deleted member shows as "Deleted member" (derived, B4)
- [x] (hand-over from CMS-06) the `content.post.slug-changed` event is handled with `oldSlug`/`newSlug`
- [x] (hand-over from FRM-08) the lock (and unlock) operation is callable by the subscriber without a permission check, and is audited
- [x] (hand-over from FRM-01) `CategoryStore.systemCategory(BLOG_DISCUSSIONS)` returns the undeletable category
- [x] (hand-over from FRM-10) creating the thread makes the post's author Watching through `Subscriptions.watch(userId, threadId)` in the same transaction (plan decision 18); a post whose author was deleted (`authorId` null) gets no row; a later publication does not add a second row or override a level the author chose; test: the author is in `recipientIds` of the first reply
- [x] (hand-over from CMS-02) `PostDirectory`'s record carries `authorId`, `title` and `excerpt` (plan decision 40); nothing is added to it here
- [x] Tests: subscriber unit and integration tests (create, replay, publish after unpublish, slug change, post with a short title, lock and unlock, system category missing is a dead letter not a silent skip); endpoint tests (no thread yet, three latest of five, a hidden Reply left out, Draft slug `404`, locked flag); a two-thread race on one `post.published` delivery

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

Built in one worktree run (slices B, A, C).

- **B forum.** Package `forum.discussion`: `DiscussionPost` (domain: the first post as the escaped excerpt and a link
  `/posts/<slug>/` "Read the post"; `relinked` rewrites every post link and is empty when nothing changes),
  `PostDiscussions` (application: `postPublished` creates the thread once or reopens it — unlock through
  `ForumModeration.lock(…, ModerationActor.system())` and relink to the current slug; `postUnpublished` locks;
  `postSlugChanged` relinks to `newSlug`; title and excerpt through `PostDirectory.findPublishedByIds`; the author Watching
  through `Subscriptions.watch` on creation only, none when `authorId` is null), subscriber
  `PostDiscussionSubscriber` (`forum.post-discussion`, the three patterns, inbox through `SubscriberDelivery`). Thread
  domain: `ThreadContent.discussion` (title 1–120 after the member rule's normalising), `Thread.startDiscussion`,
  `Thread.rewriteFirstPost` (no "edited" marker; the version moves, so an open moderator edit of the old text gets
  `409 CONFLICT`). `ThreadStore.insertDiscussion` (`ON CONFLICT (post_id) WHERE post_id IS NOT NULL DO NOTHING`: the
  loser of a race waits for the winner and reads its row, so "already created" needs no aborted transaction) and
  `lockByPostId`. Facade `ThreadDirectory.discussionOf(postId)` → `Discussion(id, number, slug, replyCount, locked,
  latestReplies)` with `DiscussionReply(number, authorId, excerpt ≤ 200, createdAt)`, visible only, the three newest
  visible, not deleted Replies oldest first (two queries). Migration `V202612120300__forum_discussion_thread_title.sql`:
  `threads_title_chk` allows 1–120 when `post_id` is set (only widens, so the previous image runs on it).
- **common.** `HtmlSanitizer`'s FORUM policy keeps a relative `href` of the form `/posts/<slug>/` (without
  `data-mention`), so the first post's link survives the FORUM policy as the spec asks; every other relative `href` is
  still dropped.
- **A content.** `content.discussion`: `GET /api/v1/public/posts/{slug}/discussion` (`viewPostDiscussion`,
  `Cache-Control: public, max-age=60`) → `PostDiscussionView {thread: DiscussionThreadView | null}`; the Post by its
  current Slug through `PostStore.findPublishedBySlug` (Draft, Scheduled, Unpublished, unknown and old Slugs `404
  NOT_FOUND`, no redirect followed); Reply authors with one `MemberDirectory.find` call (none without Replies), a
  deleted account as `author: null`.
- **C frontend.** `features/blog`: `usePostDiscussion` (key `blogKeys.discussion(slug)`, no retry), `relativeTime`
  (`Intl.RelativeTimeFormat`), `DiscussionPanel` in CMS-12's slot: heading "Discussion", the latest Replies (avatar,
  display name or "Deleted member", relative time, excerpt as text), "Join the discussion (n replies)" to the thread,
  "Discussion closed." when locked, "Discussion opens shortly." for `thread: null`, "Loading the discussion…" in a
  section that keeps its height; a failed request renders nothing. Public chunk only; no forum code imported.
- **Checks.** `./mvnw -B clean verify -Dmodule=forum` (259 unit, 138 IT), `-Dmodule=content` (277, 198),
  `-Dmodule=common` (196, 38), `-Dmodule=notification` (268, 145; its three `ThreadDirectory` test fakes gained
  `discussionOf`), `spotless:check`, `sh scripts/gen-api.sh`; frontend `format:check`, `lint`, `typecheck`, `test`
  (671), `build` with the bundle check green. Tests: `DiscussionPostTest` (17), `HtmlSanitizerTest` (post links),
  `PostDiscussionsIT` (12: create with the author in `recipientIds` of the first Reply, replay and second publication
  with the author's own level kept, short title, deleted author, post no longer Published, a two-thread race of two
  events for one post, missing system category fails the delivery with no inbox row, lock/unlock audited as `system`,
  unpublish while Published again, slug change without "edited" marker and replays, slug change before the thread,
  payload without `postId`), `PostDiscussionIT` (6: no thread yet, three latest of five with hidden, pending and
  deleted Replies left out and a deleted account, locked flag, hidden thread, Draft/unknown/old Slug and Unpublished
  `404`), `DiscussionPanel.test.tsx` (4), `relativeTime.test.ts` (3).
- **Deviations.** (1) The FORUM sanitizer gained the `/posts/<slug>/` exception (common), since the spec's relative link
  would otherwise be dropped. (2) The title check of `forum.threads` was widened by a migration, since the spec's "Q3
  review" case broke the database check, not only `ThreadContent`. (3) A deleted Reply author is `author: null` (as
  FRM-04's `ReplyView`); the panel shows "Deleted member". (4) An event for a post that is not Published when it is
  handled does nothing on `published` (no thread for a post unpublished meanwhile) and `unpublished` does not lock a
  post Published again by then, so out-of-order deliveries settle on the post's current state. (5) A locked thread's
  link reads "Read the discussion (n replies)" instead of "Join …". (6) The thread title does not follow a later title
  change of its post (the spec names none).
- **Endpoint cases.** The public GET has no body or permission: its cases are success, not found, and the hidden/locked
  states; no validation or conflict case exists.

