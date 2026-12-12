# FRM-13 — Member activity

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ identity, frontend) |
| Status | Done |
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

- [x] Public profile shows the member's threads, replies, reactions received, accepted answers; hidden content excluded
- [x] Counts are queries over the forum's rows, no counter table (plan decision 21): threads and replies with `status VISIBLE` and not deleted, in threads that are themselves visible; reactions received on those posts; accepted answers = the member's replies that are some visible thread's accepted answer (derived)
- [x] `HIDDEN`, `PENDING_APPROVAL` and soft-deleted posts, and every post of a hidden thread, never appear in a count or a list; hiding and restoring changes the numbers at the next read (derived)
- [x] The handle is resolved by `MemberDirectory` (`findByHandles` of FRM-05, or a new `findByHandle` when the single lookup is wanted); an unknown handle or a deleted account answers `404 NOT_FOUND`, as the public profile does; a banned or muted member's activity stays visible (derived)
- [x] Lists are paginated, one query per page plus one count, author names not needed (the page is about one member), thread titles come from the same query; the author indexes `threads(author_id, created_at)` and `replies(author_id, created_at)` serve them (derived)
- [x] (hand-over from FRM-15) `ForumActivity` returns `daysVisited`, `readMinutes` and `lastSeenOn` from `forum.member_activity` (zeros and null when the member has no row); visit data is never in a public endpoint (derived)
- [x] (hand-over from FRM-12) `upheldReports` is the number of reports with status `UPHELD` whose target is the member's thread, reply or profile, taken from FRM-12's report store; zero before any report exists (derived)
- [x] `ForumActivity` has a unit test per count with a hidden, a deleted and a pending post, and an integration test that two members' numbers do not mix (derived)
- [x] The identity profile response is unchanged: the SPA fetches the forum summary separately, so identity does not depend on forum (derived)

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

Slice A (forum):

- No migration: the author indexes `threads_author_idx`, `replies_author_idx` (FRM-03, FRM-04) and the primary key of
  `reactions` (target first, FRM-06) serve every query; `V202612121700__forum_activity_indexes.sql` was not needed. No
  event, no new error code (`NOT_FOUND`, `VALIDATION_FAILED` exist), no new table.
- Package `forum.activity`: `ActivityList` (domain), the port `ActivityStore` with `JdbcActivityStore` (one grouped query
  per figure for a set of authors; one page query with the Thread's number, Slug and title and one count per list; the
  visibility filter is in the SQL), `ReadMemberActivity` (`getMemberForumSummary`, `listMemberForumActivity`),
  `ForumActivityReads` (implements `forum.facade.ForumActivity`), `MemberActivityController` (the two public `GET`s).
- `forum.facade.ForumActivity.activityOf(Set<UUID>)` → `MemberActivity` for every id: the post counts, FRM-12's
  `ReportStore.upheldAgainst` and FRM-15's Visit data through a new batched `MemberActivityStore.visitsOf(ids)`; six
  queries per call whatever the number of Members, at most 500 ids (`MAX_IDS`, as `MemberDirectory`), read only,
  `@Transactional(readOnly = true)` joining the caller's transaction, no permission (identity's nightly job calls it).

Slice B (identity): none, as decision 54 says: the Handle is resolved with FRM-05's `MemberDirectory.findByHandles`.

Slice C (frontend): `features/forum/activity/` (`api.ts` with the key factory `memberActivityKeys`, `types.ts` aliasing
the generated types, `MemberActivityTabs`), rendered at the end of the existing `MemberPage` (two lines). The summary
line, four tabs (Threads, Replies, Reactions received, Accepted answers), 20 items a page with antd `Pagination`, `?tab=`
and `?page=` in the address, an empty state per tab, links `/forum/t/<n>/<slug>` and `#reply-<k>`. The public chunk
check passes.

Checks: `./mvnw -B clean verify -Dmodule=forum` green (369 unit tests, 240 integration tests, of which
`ReadMemberActivityTest` 10, `ForumActivityReadsTest` 5, `ForumActivityIT` 13), `spotless:check` green,
`sh scripts/gen-api.sh` (api.ts: `getMemberForumSummary`, `listMemberForumActivity`, `MemberForumSummary`,
`ReactionsReceived`, `ActivityItem`, `ActivityPage`; `OpenApiDocumentIT` passes through it). Frontend: `format:check`,
`lint`, `typecheck`, `test` (134 files, 750 tests, of which `MemberActivityTabs.test.tsx` 5) and `build` with the bundle
check green.

Endpoint cases (`ForumActivityIT`): success (summary by kind, each list), validation (`kind=LIKES`, `size=0`, `size=51`,
`page=-1` → `400 VALIDATION_FAILED`), not found (unknown Handle, deleted account → `404 NOT_FOUND`). Forbidden: the reads
are public and nothing on them is restricted, so the case is the data-level one: a Moderator's token still gets no hidden
post. Business-rule conflict: none exists for a read-only endpoint.

Decisions and deviations:

- The spec asks for a unit test per count with a hidden, a deleted and a pending post. The exclusion lives in the SQL
  (spec §5: "in the query, not in the response mapper"), so those cases are in `ForumActivityIT` against PostgreSQL
  (each count with a hidden, a pending and a deleted post and the posts of a hidden Thread, plus hide-and-restore); the
  unit test `ForumActivityReadsTest` covers how the facade puts the three sources together, zeros, the batch and the limit.
- `upheldReports` is FRM-12's hand-over as built: the number of Report decisions that upheld Reports on the Member's
  Threads, Replies or profile, so three Reports closed by one decision count once (the spec's "number of reports").
- `REACTED` lists the Member's visible posts (first posts and Replies) with at least one Reaction, most Reactions first,
  then newest; an item's `kind` is the post's (`THREAD` or `REPLY`), not the list's. `ACCEPTED` and `REPLIES` items are
  Replies.
- `kind` defaults to `THREADS` and is a string checked in the application (an unknown value is `400 VALIDATION_FAILED`,
  as the Thread list's `sort`); a Handle that cannot be one (`[a-z0-9_]{3,20}` after lower-casing) is `404` without a
  lookup; an upper-case Handle is matched in lower case.
- `excerpt` is `left(text, 200)` in SQL, no ellipsis. Deleted Replies never appear, so an excerpt is never empty.
- The two existing `MemberPage` test files stub `MemberActivityTabs` with one `vi.mock` line each, because they answer
  every request with the profile; the tabs have their own tests.

Integration notes (brought onto the forum group branch after FRM-11 and FRM-14):

- FRM-14's `PENDING_APPROVAL` Threads and Replies stay out of every count and list: the SQL keeps only `VISIBLE`, not
  deleted posts in a visible Thread, as the rest of the forum does. `ForumActivityIT` gained
  `activityOf_pendingApprovalPosts_areLeftOutOfCountsAndListsUntilApproved` (a pending Thread and a pending, accepted
  Reply with Reactions count nowhere, in the facade, the four lists and the summary, until they are approved). No code
  change was needed; FRM-11 touches none of FRM-13's reads.

Follow-ups: none required. IDN-15 consumes `ForumActivity.activityOf` in batches of at most 500.

