# FRM-13 — Member activity

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ identity, frontend) |
| Status | Planned |
| Depends on | FRM-06, FRM-07, FRM-12, FRM-15 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-13 |

Slices: A forum · B identity · C frontend

## 1. Goal

Anyone reading a Member's public profile sees what they did in the forum: Threads, Replies, Reactions received and Accepted
answers. The same numbers, with visit data and upheld reports, reach identity through `ForumActivity` for the trust levels.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/public/forum/members/{handle}/summary` | public | — | `200 {threads, replies, reactionsReceived: {total, byKind}, acceptedAnswers}` | `404 NOT_FOUND` (unknown handle, deleted account) |
| GET | `/api/v1/public/forum/members/{handle}/activity` | public | `kind` (`THREADS`/`REPLIES`/`ACCEPTED`/`REACTED`), `page`, `size` (≤ 50, default 20) | `200 {items: [{kind, threadNumber, threadSlug, threadTitle, replyNumber, excerpt, createdAt, reactionCount}], page, size, total}` newest first (`REACTED`: most reactions first) | `400 VALIDATION_FAILED`, `404 NOT_FOUND` |

`excerpt` is at most 200 characters of `*_text`. Method names: `getMemberForumSummary`, `listMemberForumActivity`.
Facade `forum.facade.ForumActivity.activityOf(Set<UUID>)` → `Map<UUID, MemberActivity>` with `{threads, replies,
reactionsReceived, acceptedAnswers, upheldReports, daysVisited, readMinutes, lastSeenOn}`: one batched call, never per member.

## 3. Rules and acceptance criteria

- [ ] Public profile shows the member's threads, replies, reactions received, accepted answers; hidden content excluded
- [ ] Counts are queries over the forum's rows, no counter table (plan decision 21): threads and replies with `status VISIBLE` and not deleted, in threads that are themselves visible; reactions received on those posts; accepted answers = the member's replies that are some visible thread's accepted answer (derived)
- [ ] `HIDDEN`, `PENDING_APPROVAL` and soft-deleted posts, and every post of a hidden thread, never appear in a count or a list; hiding and restoring changes the numbers at the next read (derived)
- [ ] The handle is resolved by `MemberDirectory` (`findByHandles` of FRM-05, or a new `findByHandle` when the single lookup is wanted); an unknown handle or a deleted account answers `404 NOT_FOUND`, as the public profile does; a banned or muted member's activity stays visible (derived)
- [ ] Lists are paginated, one query per page plus one count, author names not needed (the page is about one member), thread titles come from the same query; the author indexes `threads(author_id, created_at)` and `replies(author_id, created_at)` serve them (derived)
- [ ] (hand-over from FRM-15) `ForumActivity` returns `daysVisited`, `readMinutes` and `lastSeenOn` from `forum.member_activity` (zeros and null when the member has no row); visit data is never in a public endpoint (derived)
- [ ] (hand-over from FRM-12) `upheldReports` is the number of reports with status `UPHELD` whose target is the member's thread, reply or profile, taken from FRM-12's report store; zero before any report exists (derived)
- [ ] `ForumActivity` has a unit test per count with a hidden, a deleted and a pending post, and an integration test that two members' numbers do not mix (derived)
- [ ] The identity profile response is unchanged: the SPA fetches the forum summary separately, so identity does not depend on forum (derived)

## 4. Data and events

No table: reads `forum.threads`, `replies`, `reactions`, `reports`, `member_activity` (FRM-03, 04, 06, 12, 15). No migration expected: the
author indexes come from FRM-03 and FRM-04 and the reaction index from FRM-06; a missing one is added as
`V202612121700__forum_activity_indexes.sql` with `CREATE INDEX IF NOT EXISTS`. No event. Slice B identity: `MemberDirectory.findByHandle(String)` only if
`findByHandles` does not already serve the lookup. Packages `forum.activity`, `forum.facade.ForumActivity` and its record.

## 5. Security

Everything public is data the profile already shows or that is public in the forum; hidden content is excluded in the query,
not in the response mapper. Visit data (days visited, reading minutes) and report counts are available to `ForumActivity`
callers (identity) only, never to a public endpoint. `size` is capped at 50. A facade call is read-only and runs in the
caller's transaction.

## 6. Frontend

Public chunk: activity tabs on `/members/<handle>` (`MemberActivityTabs` inside the existing `MemberPage`): Threads, Replies,
Reactions received, Accepted answers, with a summary line of the counts, a pager, and links to `/forum/t/<n>/<slug>`
(`#reply-<k>` for a reply). Empty states per tab; tab changes keep the page in the URL (`?tab=`). Tests: tab rendering with
mock data, empty state, link targets.

## 7. Result
