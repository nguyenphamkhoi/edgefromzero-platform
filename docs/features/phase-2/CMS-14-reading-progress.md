# CMS-14 — Reading progress

| | |
|---|---|
| Phase | 2 — Community |
| Module | content (+ frontend) |
| Status | Done |
| Depends on | CMS-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, CMS-14 |

Slices: A content · C frontend

## 1. Goal

A signed-in Member's post is marked read when they reach its end, or by hand; the series page shows which Lessons they have
read.

## 2. API

All need an access token (`/api/v1/me/**`); the rows are the token's subject's own.

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| PUT | `/api/v1/me/reading-progress/{postId}` (`markPostRead`) | authenticated | — | `204` (idempotent; the first `read_at` is kept) | `401 UNAUTHENTICATED`, `404 NOT_FOUND` (unknown or not published) |
| DELETE | `/api/v1/me/reading-progress/{postId}` (`markPostUnread`) | authenticated | — | `204` (also when nothing was marked) | `401`, `404` (unknown id) |
| GET | `/api/v1/me/reading-progress` (`listMyReadingProgress`) | authenticated | `seriesSlug?`, `postId?`, `page` (from 0), `size` (1–100, default 100) | `200 {items: [{postId, postSlug, readAt}], page, size, total}`, published posts only, newest `read_at` first | `401`, `400 VALIDATION_FAILED`, `404` (unknown `seriesSlug`) |

## 3. Rules and acceptance criteria

- [x] A member's lesson is marked read when the end of the post is reached (or by hand); series page shows the progress; `GET /api/v1/me/reading-progress`
- [x] Scope is any published post, not only Lessons (plan decision 27); marking is `INSERT … ON CONFLICT (user_id, post_id) DO NOTHING`, so repeated and simultaneous requests leave one row and the earliest `read_at` (derived)
- [x] A post that is not published cannot be marked (`404`); rows of a post unpublished later stay stored and are hidden from the list until it is published again (derived)
- [x] The list returns only the caller's rows; `seriesSlug` limits it to that Series' published Lessons, `postId` to one post; at most 100 per page (derived)
- [x] Another member's progress is never readable or changeable: there is no id in the path that names a member, and a test with two members shows each sees only their own rows (derived, CODING_RULES: data-level check)
- [x] (hand-over from CMS-04) the series page's progress slots are filled: a check mark per read Lesson and "n of m read" for the Series, from one call with `seriesSlug`; guests see no slot
- [x] End of post: an `IntersectionObserver` on a sentinel after the body fires `PUT` once per page view for a signed-in member; a visible "Mark as read" / "Mark as unread" button does the same by hand, with an accessible label and `aria-pressed` (derived)
- [x] (hand-over from CMS-01) the content exporter adds `reading_progress` to `content.json` (`postSlug`, `readAt`), and the `content.account-deletion` subscriber deletes the member's rows; the subscriber stays idempotent (derived, plan decision 33)
- [x] Tests: unit test of the mark logic port; integration tests: mark, mark twice, unmark, unmark never marked, Draft `404`, list filters, two members isolated, unauthenticated `401`, bad paging `400`, 20-thread simultaneous mark → one row; export contains the rows; the deletion subscriber removes them and a second delivery has no effect; Vitest for the marker (fires once, not for guests) and the series progress

## 4. Data and events

Schema `content`, migration `content/V202612120900__content_reading_progress.sql` (prefix `V2026121209`): table
`reading_progress` (`user_id UUID` with no foreign key (another module), `post_id` foreign key to `posts`, `read_at TIMESTAMPTZ`;
primary key (`user_id`, `post_id`); index on `post_id`). DATABASE §5 row becomes "built". Subscribes to `identity.user.deleted`
through the existing `content.account-deletion`; no event published; reading progress is personal data (DATABASE §2.5).

## 5. Security

Authenticated endpoints, no extra permission; `user_id` always comes from the token's `sub`. Rows are the member's own personal
data: exported and deleted with the account. Nobody else, staff included, reads them (no admin endpoint). The general rate
limiter applies; no content of the post is returned.

## 6. Frontend

`public` chunk (`features/blog`): `useReadingProgress(postId)` and `ReadMarker` on `PostPage` (end sentinel plus button), and
`SeriesProgress` filling CMS-04's slots on `SeriesPage`; TanStack Query hooks in `api.ts` with a key factory, invalidating the
series and post keys after a mutation. Nothing from `features/admin` or an editor package.

## 7. Result

Slices A (content) and C (frontend) done.

- A content: migration `V202612120900__content_reading_progress.sql` (`reading_progress`, primary key (`user_id`,
  `post_id`), `reading_progress_post_fk` `ON DELETE CASCADE`, index `reading_progress_post_idx`). New package
  `content.progress`: application `MyReadingProgress` (`markPostRead`: `404` unless the Post is `PUBLISHED`, then
  `INSERT … ON CONFLICT DO NOTHING` with the `Clock`'s time in microseconds; `markPostUnread`: `404` only for an unknown
  id; `listMyReadingProgress`: paging `400`, unknown `seriesSlug` `404`), `ReadingProgressExport`,
  `ReadingProgressErasure`, port `ReadingProgressStore` and `JdbcReadingProgressStore` (list and count share one `FROM`
  that joins `posts` with `status = 'PUBLISHED'` and, for a Series, `series_lessons`; newest `read_at`, then `post_id`
  first). `MyReadingProgressController` (`/api/v1/me/reading-progress`: `listMyReadingProgress`, `markPostRead`,
  `markPostUnread`; the member from the token's `sub`, `Cache-Control: private, no-store`). `ContentDataExporter` adds
  `reading_progress` (`postSlug`, `readAt`, oldest first, rows of unpublished posts included); `PostAccountDeletion`
  (`content.account-deletion`) also deletes the member's rows in its transaction. `PublicPost` gained `id`, so the Post
  page can name the Post. No event published, no new error code. Tests: `MyReadingProgressTest` (10, the store port
  through `FakeReadingProgressStore`: first time kept, `404` cases, unmark, filters, hidden while unpublished, paging,
  `400`, export and erasure), `ContentDataExporterTest` (export section), `ReadingProgressIT` (15: mark, mark twice,
  Draft/Unpublished/unknown `404`, not-a-UUID `400`, 20 simultaneous marks → one row, unmark and unmark never marked,
  unknown id `404`, list filters and paging, unpublished later hidden and stored, two members isolated, bad paging `400`,
  unknown Series `404`, `401` on all three, export, deletion subscriber once with its inbox row).
- C frontend: `features/blog/api.ts` keys `readingProgress`, `postProgress`, `seriesProgress`; hooks
  `usePostReadingProgress`, `useSeriesReadingProgress` (only when signed in) and `useSetPostRead` (`PUT`/`DELETE`,
  invalidates every Reading progress key); `useReadingProgress(postId)`; `ReadMarker` after the body on `PostPage`
  (sentinel with an `IntersectionObserver`, one `PUT` per page view, "Mark as read" / "Mark as unread" with
  `aria-pressed`, keyed by the Post's id); `SeriesProgress` fills CMS-04's slots (a check mark per read Lesson, "n of m
  read") from one `seriesSlug` call; guests see nothing and send nothing. Tests: `ReadMarker` (4), `SeriesProgress` (2),
  `PostPage` (read-marker slot).
- Checks: `./mvnw clean verify -Dmodule=content` (269 unit, 168 integration tests), `spotless:check`, `gen-api.sh`;
  frontend `format:check`, `lint`, `typecheck`, `test` (580), `build` with the bundle check green.
- Deviations: (1) `PublicPost` carries the Post's `id` (the API names Posts by id, the Post page knew only the Slug).
  (2) `LessonProgressSlot` takes `seriesSlug` beside `lesson`, so every slot shares the Series' one query. (3) Once the
  Member presses the button, the end-of-body sentinel no longer marks the Post on that page view (their choice stands).
  (4) "n of m read" uses the list's `total`, so it is exact; the check marks come from the first 100 rows (newest
  first), which covers every Series of 100 Lessons or fewer. (5) The export lists rows of Posts unpublished since, by
  their current Slug (still the member's data); the list hides them. (6) The foreign key cascades like the view tables'
  (posts are never deleted today).
