# FRM-15 — Read tracking

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Done |
| Depends on | FRM-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-15 |

Slices: A forum · C frontend

## 1. Goal

A logged-in Member sees how many Replies of each Thread they have not read and jumps to the first unread one. The same
"seen" ping feeds the visit data (days visited, reading minutes) that profiles and trust levels use.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/forum/threads/{number}/seen` | authenticated member | `{lastReadNumber}` (0 = first post only) | `204` | `400 VALIDATION_FAILED` (negative, or above the thread's highest visible reply number), `401`, `404 THREAD_NOT_FOUND` |

For a caller with a valid bearer token, the public reads gain fields (guests see none): thread list items (FRM-03) get
`readState: {lastReadNumber, unreadCount}` (`lastReadNumber` null when the thread was never opened), and the thread view
gets `firstUnread: {number, page}` or null, `page` being the 0-based page of 20 replies that holds it. Method name:
`markThreadSeen`.

## 3. Rules and acceptance criteria

- [x] Per member and thread the last read reply number; unread counts on lists; "jump to first unread"
- [x] The ping stores `max(stored, lastReadNumber)` in `read_states` by an atomic upsert, so an older page or a second tab cannot move the position back; the first post counts as read at 0 (derived)
- [x] `unreadCount` is the number of visible, not deleted replies with a number above `lastReadNumber` (all of them for a thread never opened), computed for the whole page of a list in one grouped query joined to the member's `read_states` rows, never one query per thread (derived)
- [x] `firstUnread` is the lowest visible, not deleted reply number above the stored position; its `page` counts the replies the reply list shows before it (deleted placeholders count, hidden ones do not); null when nothing is unread (derived)
- [x] The author of a thread starts with `lastReadNumber` 0; creating a reply moves the author's position to the new number only when they had read every earlier reply, so their own post never marks others as read (derived; this feature adds the calls to FRM-03's and FRM-04's create methods)
- [x] Visit data (plan decision 21): each ping upserts `forum.member_activity`: `last_seen_on` becomes today's UTC date and `days_visited` grows by 1 when the date changed; `read_minutes` grows by 1 only when at least 60 seconds passed since `last_counted_at`, decided by one conditional `UPDATE` so parallel pings count once; every date and instant comes from `Clock` (derived)
- [x] A hidden or unknown thread answers `404`; a muted or banned member still reads and keeps their position (reading is not a write); the endpoint refuses a guest (derived)
- [x] `forum.account-deletion` deletes the member's `read_states` rows and `member_activity` row; `ForumDataExporter` adds `activity {daysVisited, readMinutes, lastSeenOn}` and `readThreads [{threadNumber, lastReadNumber}]` (plan decision 33) (derived)
- [x] Tests: monotonic position, an older ping ignored, unread counts across hidden and deleted replies, the 60-second rule at 59 and 60 seconds, a new day, 10 parallel pings counting one minute, `firstUnread` page on a 45-reply thread, a guest sees no `readState`, the five endpoint cases (derived)

## 4. Data and events

DATABASE §6: `read_states` (`user_id`, `thread_id` fk `threads` on delete cascade, `last_read_number`, `created_at`,
`updated_at`; primary key (`user_id`, `thread_id`), index on `thread_id`); `member_activity` (`user_id` primary key,
`days_visited`, `read_minutes`, `last_seen_on`, plus `last_counted_at TIMESTAMPTZ`, which the "at most once a minute" rule
needs: DATABASE §6 row to be amended). Migration `V202612120600__forum_read_states.sql`. No event. Subscribes already to
`identity.user.deleted` through FRM-03's `forum.account-deletion`, extended here. Package `forum.readtracking`.

## 5. Security

A member writes only their own rows (`user_id` is the token's subject; no id in any path), so there is no other member's row
to reach. The ping carries a number, not text; it is cut off at the highest visible reply number so it cannot probe hidden
replies. Visit data is personal data: exported, deleted with the account, never in a public response (FRM-13 exposes it to
identity only through `ForumActivity`). The request rate limiter covers abuse.

## 6. Frontend

Public chunk: `UnreadBadge` on thread rows ("3 new", a dot for a never-opened thread), a "Jump to first unread" link on rows
and on the thread header (`/forum/t/<n>/<slug>?page=<p>#reply-<k>`), the useThreadSeen hook: on a thread page it sends the
highest reply number of the shown page once the last reply of that page is visible (IntersectionObserver) and repeats
every 60 seconds while the tab is visible (`visibilitychange`), then invalidates the thread list keys. Guests see none of it.
Tests: badge text, link target, ping timing with fake timers, no ping for a hidden tab.

## 7. Result

Slice A (forum):

- Migration `V202612120600__forum_read_states.sql` (`forum.read_states`, `forum.member_activity`, DATABASE §6). Package
  `forum.readtracking`: the domain record `SeenPing` (position ≥ 0 and at most the highest shown Reply, the UTC visit
  day, the 60-second Reading minute), `ReadTracking` (`markThreadSeen`, `threadStarted`, `replyPosted`, `readStatesOf`,
  `firstUnreadOf`, `eraseMember`), `ReadTrackingExport`, the ports `ReadStateStore` and `MemberActivityStore` with their
  JDBC adapters, `ReadTrackingController` (`POST /api/v1/forum/threads/{number}/seen`, `markThreadSeen`). No new error
  code (`VALIDATION_FAILED`, `THREAD_NOT_FOUND` exist), no event.
- The public thread list and thread view take the optional bearer token (`Authentication` on `ThreadController`);
  `ThreadListItem.readState` and `ThreadView.firstUnread` are nullable and null for a guest. A list page adds one grouped
  query (`unnest` of the page's ids, left-joined to the member's `read_states` and the unread Replies); the view adds one
  query for the first Unread Reply and its page.
- `ManageThreads.startThread` puts the author at 0; `ManageReplies.postReply` moves the author to the new Reply in one
  `INSERT … SELECT … WHERE NOT EXISTS` (no shown, not deleted Reply between their position and the new one), under the
  Thread's row lock. `ForumMemberErasure` deletes read states and visit data; `ForumDataExporter` adds `activity` and
  `readThreads`.

Checks: `./mvnw clean verify -Dmodule=forum` (174 unit, 72 integration tests, of which `ReadTrackingTest` 12,
`SeenPingTest` 4, `ReadTrackingIT` 13) green, `spotless:check` green, `sh scripts/gen-api.sh` (api.ts: the `seen`
operation, `ReadState`, `FirstUnread`, `MarkThreadSeenRequest`).

Decisions and deviations:

- "Highest visible reply number" is the highest number of a `VISIBLE` Reply, deleted placeholders included (the reply list
  shows them, so the page's last number can be one); a hidden Reply's number is refused.
- The endpoint needs a signed-in account and no permission: an unverified Member (no `FORUM_PARTICIPATE`) and a muted one
  read and keep their position; there is no Mute or `MemberDirectory` check, so a ping costs no identity call.
- A never-opened Thread counts as position 0 for `firstUnread` (its first Reply, when one is shown) and for `unreadCount`
  (every shown, not deleted Reply); `lastReadNumber` stays null in `readState`.
- The first counted ping of a Member (`last_counted_at` null) counts a Reading minute, so one page read counts one minute
  and 10 parallel first pings count one.
- A Reply's author with no row and an unread earlier Reply gets no row (they stay "never opened" until their first ping).
- `member_activity` has no audit columns (DATABASE lists none; it is a counter row). `activity` in the export is null for
  a Member who never pinged.
- The endpoint's "business-rule conflict" case is the older ping that leaves the position (`204`, no move back): the
  feature has no `409`.
- The 59/60-second rule and the new day are tested at the application (fake store with a movable clock) and at the JDBC
  adapter with chosen instants, since integration tests take the real `Clock`.

Slice C (frontend):

- `useMarkThreadSeen` in `forum/api.ts` (the ping; on success it invalidates the thread list keys, not the thread view);
  `ReadState`, `FirstUnread`, `MarkThreadSeenRequest` aliased in `types.ts`.
- `useThreadSeen` (`forum/useThreadSeen.ts`): an `IntersectionObserver` on an empty element after the page's last reply
  (around "No replies yet." for a thread without replies); once it is on screen and the tab is visible it sends the
  highest reply number of the shown page (0 with no replies), then every 60 seconds while the tab is visible
  (`visibilitychange` stops and restarts the interval). `ReplyList` calls it for a signed-in member only, never with
  placeholder data of the previous page.
- `UnreadBadge` and `JumpToUnreadLink` (`components/UnreadBadge.tsx`) on the Category page's rows: "3 new", a dot
  ("Not opened yet") for a never-opened Thread, nothing for a read Thread or a guest. The thread header's "Jump to first
  unread" follows `firstUnread` (`?page=` from 1 = server page + 1). Path helpers in `forum/readTracking.ts`.

Checks: `corepack pnpm install --frozen-lockfile`, `format:check`, `lint`, `typecheck`, `test` (78 files, 459 tests; new
`readTracking.test.ts` 5, `UnreadBadge.test.tsx` 5, `useThreadSeen.test.tsx` 5), `build` with the bundle check green.

Decisions and deviations (frontend):

- A row's jump link targets the Reply after `lastReadNumber`, on the page its number gives (`replyPage`), since a list
  row carries no `firstUnread`: a hidden Reply before it can put it on an earlier page (the same limit as FRM-04's reply
  links). The thread header's link is exact. A never-opened Thread gets the dot and no jump link (it starts at the top).
- The observed element is the end of the last reply (an empty element after it), so the ping waits until the last reply
  has been read through rather than when its first line shows.
- A tab that becomes visible again restarts the 60-second interval without an immediate ping. A browser without
  `IntersectionObserver` sends no ping (jsdom has none, so the other page tests send none either).
- After a ping only the thread list keys are invalidated (§6); the open thread's `firstUnread` stays as loaded until
  the thread is fetched again.
- No new error code and no new UI error: a failed ping shows nothing.

Integration notes (forum group branch, on FRM-10, FRM-05, FRM-02 and CMS-09):

- `ManageThreads.startThread` and `ManageReplies.postReply` keep FRM-10's Auto-watch and FRM-05's Mentions and add the
  author's Read position after them; both constructors take every dependency (`Subscriptions`, `RecipientPicker`,
  `Mentions`, `ReadTracking`).
- `ForumMemberErasure` deletes subscriptions and settings (FRM-10), Mentions (FRM-05), and read states and visit data.
- `ForumDataExporter` writes `threads`, `replies`, `subscriptions`, `settings`, `reactions`, `activity` and
  `readThreads`; it builds the part in a `HashMap`, since `activity` is null for a Member who never pinged.
- FRM-02's tag list (`/forum/tag/<slug>`) goes through the same `listThreads`, so its items carry `readState`, and its
  rows reuse `ThreadRow`, so they show the unread badge and the jump link. CMS-09's forum search results are search hits,
  not thread list items, and carry no Read state.

Checks after the integration: `./mvnw clean verify -Dmodule=forum` (306 unit, 175 integration tests) green,
`spotless:check` green, `gen-api.sh` (no change to api.ts); frontend `format:check`, `lint`, `typecheck`, `test` (124
files, 705 tests), `build` with the bundle check green.
