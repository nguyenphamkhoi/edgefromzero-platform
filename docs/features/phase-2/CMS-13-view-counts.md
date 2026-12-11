# CMS-13 — View counts

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Planned |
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

- [ ] One view per visitor per post per day (hash of IP + user agent + day, never stored raw; known bots excluded); raw counts rolled up hourly; shown to staff on the post list and the dashboard
- [ ] Visitor hash = SHA-256 of the day's random salt, the client IP (`ClientIpResolver`) and the user agent; the day is the UTC date from the injected `Clock`; the hash is stored as 64 hex characters; the IP and the user agent are never stored or logged (derived, plan decision 25)
- [ ] The salt (32 random bytes from `SecureRandom`) lives in `content.view_salts`, created on the first ping of a day by `INSERT … ON CONFLICT DO NOTHING` then read back; a salt is deleted by the roll-up once its day is over, so a past hash cannot be recomputed (derived)
- [ ] Insert into `post_views_raw` is `ON CONFLICT DO NOTHING` on (`post_id`, `day`, `visitor_hash`): the same visitor twice in a day, even in two simultaneous requests, counts once (derived)
- [ ] Known bots are not counted: an empty `User-Agent` or one containing (case-insensitive) `bot`, `crawler`, `spider`, `slurp`, `facebookexternalhit`, `headless`, `curl`, `wget`, `python-requests`; the list is a constant in the domain with a unit test (derived)
- [ ] Job `content.view-rollup` (hourly, `@SchedulerLock(name = "content.view-rollup")`, cron `platform.content.view-rollup-cron`, `-` in tests): moves raw rows of days before today into `post_views_daily` in batches of 10 000 with one statement (delete returning, grouped insert, `ON CONFLICT (post_id, day) DO UPDATE SET views = views + excluded.views`), then deletes salts of earlier days; running it twice changes nothing (derived)
- [ ] A post's views = sum of its `post_views_daily` + count of today's raw rows; the staff list reads the figures for the page's post ids in one grouped query, never per row (derived)
- [ ] (hand-over to ADM-03) `content.facade.PostStats`: `counts()` returns the number of posts per status, `views(LocalDate from, LocalDate to)` the total views in the range
- [ ] Only published posts are counted; a ping for a Draft slug answers `404` and leaves no row (derived)
- [ ] Tests: unit tests for the hash (same inputs equal, another day or salt different), bot list, roll-up arithmetic; integration tests: ping twice → one view, two visitors → two, bot → `204` and none, unknown slug `404`, roll-up moves yesterday's rows and keeps today's, totals combine both tables, a second run is a no-op; a multi-thread test (20 simultaneous pings of one visitor → one row); `429` with `Retry-After`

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
