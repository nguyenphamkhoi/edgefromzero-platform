# FRM-15 — Read tracking

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Planned |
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

- [ ] Per member and thread the last read reply number; unread counts on lists; "jump to first unread"
- [ ] The ping stores `max(stored, lastReadNumber)` in `read_states` by an atomic upsert, so an older page or a second tab cannot move the position back; the first post counts as read at 0 (derived)
- [ ] `unreadCount` is the number of visible, not deleted replies with a number above `lastReadNumber` (all of them for a thread never opened), computed for the whole page of a list in one grouped query joined to the member's `read_states` rows, never one query per thread (derived)
- [ ] `firstUnread` is the lowest visible, not deleted reply number above the stored position; its `page` counts the replies the reply list shows before it (deleted placeholders count, hidden ones do not); null when nothing is unread (derived)
- [ ] The author of a thread starts with `lastReadNumber` 0; creating a reply moves the author's position to the new number only when they had read every earlier reply, so their own post never marks others as read (derived; this feature adds the calls to FRM-03's and FRM-04's create methods)
- [ ] Visit data (plan decision 21): each ping upserts `forum.member_activity`: `last_seen_on` becomes today's UTC date and `days_visited` grows by 1 when the date changed; `read_minutes` grows by 1 only when at least 60 seconds passed since `last_counted_at`, decided by one conditional `UPDATE` so parallel pings count once; every date and instant comes from `Clock` (derived)
- [ ] A hidden or unknown thread answers `404`; a muted or banned member still reads and keeps their position (reading is not a write); the endpoint refuses a guest (derived)
- [ ] `forum.account-deletion` deletes the member's `read_states` rows and `member_activity` row; `ForumDataExporter` adds `activity {daysVisited, readMinutes, lastSeenOn}` and `readThreads [{threadNumber, lastReadNumber}]` (plan decision 33) (derived)
- [ ] Tests: monotonic position, an older ping ignored, unread counts across hidden and deleted replies, the 60-second rule at 59 and 60 seconds, a new day, 10 parallel pings counting one minute, `firstUnread` page on a 45-reply thread, a guest sees no `readState`, the five endpoint cases (derived)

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
