# CMS-13 — View counts

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Done |
| Depends on | CMS-12 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-13 |

Slices: A content · C frontend

## 1. Goal

Staff see how often each post is read, without the platform ever storing a reader's address: one View per visitor per post
per day, known bots excluded.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/public/posts/{slug}/views` (`recordPostView`) | public | — (no body; the client IP and the `User-Agent` header are read by the server) | `204` always for a published post, counted or not (a bot, a repeat and a first visit look the same) | `404 NOT_FOUND` (unknown, not published, old slug), `429 RATE_LIMITED` |
| GET | `/api/v1/posts` (CMS-01, `POST_WRITE`) | `POST_WRITE` | as CMS-01 | each item gains `views` (total: daily rows plus today's raw rows) | as CMS-01 |

## 3. Rules and acceptance criteria

- [x] One view per visitor per post per day (hash of IP + user agent + day, never stored raw; known bots excluded); raw counts rolled up hourly; shown to staff on the post list and the dashboard
- [x] Visitor hash = SHA-256 of the day's random salt, the client IP (`ClientIpResolver`) and the user agent; the day is the UTC date from the injected `Clock`; the hash is stored as 64 hex characters; the IP and the user agent are never stored or logged (derived, plan decision 25)
- [x] The salt (32 random bytes from `SecureRandom`) lives in `content.view_salts`, created on the first ping of a day by `INSERT … ON CONFLICT DO NOTHING` then read back; a salt is deleted by the roll-up once its day is over, so a past hash cannot be recomputed (derived)
- [x] Insert into `post_views_raw` is `ON CONFLICT DO NOTHING` on (`post_id`, `day`, `visitor_hash`): the same visitor twice in a day, even in two simultaneous requests, counts once (derived)
- [x] Known bots are not counted: an empty `User-Agent` or one containing (case-insensitive) `bot`, `crawler`, `spider`, `slurp`, `facebookexternalhit`, `headless`, `curl`, `wget`, `python-requests`; the list is a constant in the domain with a unit test (derived)
- [x] Job `content.view-rollup` (hourly, `@SchedulerLock(name = "content.view-rollup")`, cron `platform.content.view-rollup-cron`, `-` in tests): moves raw rows of days before today into `post_views_daily` in batches of 10 000 with one statement (delete returning, grouped insert, `ON CONFLICT (post_id, day) DO UPDATE SET views = views + excluded.views`), then deletes salts of earlier days; running it twice changes nothing (derived)
- [x] A post's views = sum of its `post_views_daily` + count of today's raw rows; the staff list reads the figures for the page's post ids in one grouped query, never per row (derived)
- [x] (hand-over to ADM-03) `content.facade.PostStats`: `counts()` returns the number of posts per status, `views(LocalDate from, LocalDate to)` the total views in the range
- [x] Only published posts are counted; a ping for a Draft slug answers `404` and leaves no row (derived)
- [x] Tests: unit tests for the hash (same inputs equal, another day or salt different), bot list, roll-up arithmetic; integration tests: ping twice → one view, two visitors → two, bot → `204` and none, unknown slug `404`, roll-up moves yesterday's rows and keeps today's, totals combine both tables, a second run is a no-op; a multi-thread test (20 simultaneous pings of one visitor → one row); `429` with `Retry-After`

## 4. Data and events

Schema `content`, migration `backend/src/main/resources/db/migration/content/V202612120400__content_post_views.sql` (prefix
`V2026121204`): `post_views_raw` (`post_id`, `day DATE`, `visitor_hash CHAR(64)`; primary key on the three; `created_at`
omitted: the day is the time), `post_views_daily` (`post_id`, `day`, `views BIGINT`; primary key on the first two),
`view_salts` (`day DATE` primary key, `salt BYTEA`). Foreign keys of both view tables to `posts` inside the schema. DATABASE
§5 rows become "built". No event; `content.view-rollup` is already in ARCHITECTURE §11. Deletion of an Author's account
changes nothing (no member data).

## 5. Security

Anonymous endpoint with write effect: the general request limiter applies (OPS-05) and each write is a no-op after the
first of the day. The count is statistics for staff, not trusted for anything else. No personal data survives the day
(only an unrecoverable hash that dies with its salt), which the privacy page may state (W15). The staff list and
`PostStats` need `POST_WRITE` and `DASHBOARD_VIEW` respectively; the public chunk exposes no count.

## 6. Frontend

`public` chunk: `useViewPing(slug)` in the slot CMS-12 gave `PostPage`: one `POST` after the article has rendered, once per
page load, errors ignored, no retry. `admin` chunk: a "Views" column on the staff post list (`/admin/posts`). Neither chunk
imports the other.

## 7. Result

Slices A (content) and C (frontend) done.

- A content: migration `V202612120400__content_post_views.sql` (`post_views_raw`, `post_views_daily`, `view_salts`,
  foreign keys `ON DELETE CASCADE`, hex and size checks, day indexes for the roll-up and the range sum). New package
  `content.view`: domain `VisitorHash` (SHA-256 of salt, day, IP and user agent, zero-byte separated, 64 hex) and
  `KnownBots` (the spec's list, empty or missing agent); application `RecordPostView` (Published lookup, `404`
  otherwise, bot check, salt `INSERT … ON CONFLICT DO NOTHING` then read back, raw insert `ON CONFLICT DO NOTHING`),
  `ViewRollup` (`rollUpBatch`, 10 000 per batch, one statement; `deletePastSalts`), `ReadPostStats implements
  content.facade.PostStats` (`counts()` → `PostCounts`, `views(from, to)`, both `DASHBOARD_VIEW`); port `ViewStore` and
  `JdbcViewStore`; job `ViewRollupJob` (`content.view-rollup`, cron `platform.content.view-rollup-cron`, default `0 5 *
  * * *`, `-` in tests, up to 1000 batches a run). `PostViewController.recordPostView` (`POST
  /api/v1/public/posts/{slug}/views`, `204`, IP from `ClientIpResolver`, optional `User-Agent`). The staff list
  (`searchStaffPosts`) gained `PostListItem.views`, read for the page's ids by one grouped query. Nothing is logged but
  the job's two counts. Tests: `VisitorHashTest` (5), `KnownBotsTest` (16), `ViewsTest` (10: ping dedupe, two visitors,
  bot, `404`, salt gone, roll-up arithmetic and batching, salts, `PostStats`), `ManagePostsTest` (+1 views in one call),
  `PostViewControllerTest` (4, web slice: `204`, no agent, `404`, `429` with `Retry-After`), `PostViewsIT` (10: twice →
  one row with only a hash and today's 32-byte salt, two visitors → two, bots → `204` and none, unknown and Draft slug
  `404` with no row, 20 simultaneous pings → one row, roll-up moves earlier days, keeps today, second run no change,
  past salts deleted and today's kept, staff list totals = daily + raw, `PostStats` with and without `DASHBOARD_VIEW`).
- C frontend: `features/blog/api.ts` `useRecordPostView` (mutation, `retry: false`); `useViewPing` posts once per page
  load and Slug after the Post rendered (a ref guards React's double effects), errors ignored; `PostPage` unchanged
  (CMS-12's slot). Admin `PostsPage`: a right-aligned "Views" column. Tests: `useViewPing` (3), `PostsPage` (+1).
- Checks: `./mvnw clean verify -Dmodule=content` (196 unit, 108 integration tests), `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (523), `build` with the bundle check green.
- Deviations: (1) A Post's Views count its raw rows of every day, not only today's, so a view is never missing between
  midnight and the next roll-up; the roll-up moves rows in one statement, so none is counted twice. (2) The hash also
  takes the day itself (the first criterion's "IP + user agent + day"), besides the day's salt. (3) The `429` test is a
  web-slice test with its own small limiter budget (`PostViewControllerTest`), so no shared integration context gets a
  per-class budget. (4) `PostStats.counts()` answers a `PostCounts` record (one field per status, zeros included)
  rather than a map, so the facade exposes no content enum. (5) `ReadPostStats` (application) implements the facade, so
  its permission and transaction sit on application methods; `views(from, to)` with `from` after `to` is `400
  VALIDATION_FAILED`. (6) The ping's lookup reads the current Slug only; an old Slug answers `404` until CMS-06 adds
  redirects (as the spec's error column says).
