# CMS-04 — Series and lessons

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Planned |
| Depends on | CMS-12 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-04 |

Slices: A content · C frontend

## 1. Goal

An Author groups posts into a Series, orders the Lessons and moves a post between Series; a reader opens `/series/<slug>/`
to see the Lessons in order and, on a post, sees "lesson n of m" with the previous and the next Lesson.

## 2. API

Author endpoints need `POST_WRITE`; the public endpoint needs nothing. Pages are `{items, page, size, total}`, size 1–100.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/series` (`listSeries`) | `POST_WRITE` | `page`, `size` | `200` page of `{id, slug, title, status, lessonCount}` | `401`, `403 FORBIDDEN` |
| POST | `/api/v1/series` (`createSeries`) | `POST_WRITE` | `{title, slug?, description, status}` | `201 SeriesDetail` | `400 VALIDATION_FAILED`, `409 SERIES_SLUG_TAKEN`, `403` |
| GET | `/api/v1/series/{id}` (`viewSeries`) | `POST_WRITE` | — | `200 SeriesDetail` with every lesson, drafts included, each with its post status | `404 NOT_FOUND`, `403` |
| PUT | `/api/v1/series/{id}` (`editSeries`) | `POST_WRITE` | `{title, description, status}` (the slug is not editable) | `200 SeriesDetail` | `400`, `404`, `403` |
| DELETE | `/api/v1/series/{id}` (`deleteSeries`) | `POST_WRITE` | — | `204` | `404`, `409 SERIES_NOT_EMPTY`, `403` |
| PUT | `/api/v1/series/{id}/lessons/{postId}` (`placeLesson`) | `POST_WRITE` | `{position}` (1-based; above the count means last) | `200 SeriesDetail`: adds the post, moves it from another Series, or reorders it inside this one | `400`, `404` (series or post), `409 POST_IN_OTHER_SERIES` (lost race on the unique constraint), `403` |
| DELETE | `/api/v1/series/{id}/lessons/{postId}` (`removeLesson`) | `POST_WRITE` | — | `204`, the later Lessons close the gap | `404`, `403` |
| GET | `/api/v1/public/series/{slug}` (`viewPublicSeries`) | public | — | `200 {slug, title, description, status, lessons: [{position, slug, title, displayTitle, kind, excerpt, publishedAt, readingMinutes}]}`, published posts only | `404 NOT_FOUND` |

`GET /api/v1/public/posts/{slug}` (CMS-12) gains an optional `series {slug, title, position, total, previous, next}`
(`previous` and `next` are `{slug, title}` or null); the field is absent when the post is in no Series.

## 3. Rules and acceptance criteria

- [ ] Series (slug, title, description, status ongoing/completed), ordered lessons (posts), move and reorder; `/series/<slug>/` lists the lessons in order with the member's progress; a post shows "lesson n of m" with previous and next
- [ ] A post is a Lesson of at most one Series (`series_lessons_post_uq`); placing it in a second Series moves it in one transaction (derived)
- [ ] Positions stay 1…k without gaps after every place and remove; `(series_id, position)` is a deferrable unique constraint, so a reorder is one transaction (derived)
- [ ] The slug comes from the title (decision 15 rule) unless given; it matches `^[a-z0-9]+(-[a-z0-9]+)*$`, at most 80 characters, and never changes after creation, so no Series redirect exists; title at most 120, description at most 500 characters (derived)
- [ ] A Series with Lessons cannot be deleted (`409 SERIES_NOT_EMPTY`); removing a Lesson never touches the post (derived)
- [ ] Any post, Draft included, can be a Lesson; the public series and "lesson n of m" count and number only published posts, so n is the rank among published Lessons and m their count (derived)
- [ ] A Series with no published Lesson still answers `200` publicly with an empty list; an unknown slug answers `404` (derived)
- [ ] The public answer and the post page never contain a Draft, Scheduled or Unpublished post's title or slug (derived, content rule)
- [ ] Previous and next skip Lessons that are not published (derived)
- [ ] (hand-over to CMS-14) the series page renders a progress slot per Lesson and one summary slot ("n of m read"); both show nothing for guests and until CMS-14 fills them; CMS-04 reads no progress data
- [ ] Tests: unit tests of the `Series` aggregate (place, move between Series, reorder, remove, gaps closed); integration tests for each endpoint (success, validation, forbidden for a Member, `404`, conflict), a draft Lesson absent from the public answer, a concurrent place of one post into two Series leaves one row and one `409` (derived)

## 4. Data and events

Schema `content`, tables `series` (S, V: `slug`, `title`, `description`, `status` `ongoing`/`completed`; `series_slug_uq`,
`series_status_chk`) and `series_lessons` (`series_id`, `post_id`, `position`, `created_at`; primary key (`series_id`,
`post_id`); `series_lessons_position_uq` deferrable; `series_lessons_post_uq`; foreign keys inside the schema, index on
`post_id` through the unique). Migration `backend/src/main/resources/db/migration/content/V202612111600__content_series.sql`
(prefix `V2026121116`). `docs/DATABASE.md` §5 rows `series` and `series_lessons` become "built". No event is published or
subscribed; a Series change is not audited (it publishes nothing and takes nothing down).

## 5. Security

Author endpoints: `@PreAuthorize("hasAuthority('POST_WRITE')")` on the application methods (a Member gets `403`, a guest
`401`). The public endpoint and the post page's `series` field read published posts only (CODING_RULES content rules).
Titles and descriptions are plain text, rendered as text. No new rate limit.

## 6. Frontend

- `admin` chunk (menu entry for `POST_WRITE`): `/admin/series` (list, create), `/admin/series/:id` (edit, lessons with
  "Move up", "Move down", "Remove", and "Add post" by title search over `GET /api/v1/posts`; moving between Series from the
  post's row asks for the target Series). Buttons, not drag and drop, so the keyboard works; labels and focus on the dialog.
- `public` chunk: `features/blog/pages/SeriesPage` at `/series/<slug>/` (status badge "Ongoing"/"Completed", ordered list,
  progress slots, "The first lesson is on its way." when empty); `SeriesNav` on `PostPage` ("Lesson 2 of 8", previous and
  next links) in the slot CMS-12 gives. `usePageTitle`; trailing-slash rule from CMS-12. The public chunk imports nothing of
  `features/admin`.

## 7. Result
