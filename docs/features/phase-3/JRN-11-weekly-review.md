# JRN-11 — Weekly review

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ notification subscriber, frontend) |
| Status | Done |
| Depends on | JRN-10 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-11 |

Slices: A journal · B notification · C frontend. Migration prefix `V2026121315`.

## 1. Goal

Each week the member gets a Weekly review of the ISO week just ended, pre-filled with its figures, top mistakes and best
and worst trades, where they write notes and a focus for the next week; a reminder tells them it is ready.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/weekly-reviews?page&size` | `JOURNAL_USE` | — | `200 {items:[{isoWeek, tradeCount, totalR, completed, createdAt}], …}` newest week first | `400 VALIDATION_FAILED` |
| GET | `/api/v1/journal/weekly-reviews/{isoWeek}` | `JOURNAL_USE` | — | `200 {isoWeek, from, to, figures, topMistakes, bestTrade, worstTrade, notes, focusNextWeek, completedAt, version}` | `400` (bad week), `404 WEEKLY_REVIEW_NOT_FOUND` |
| POST | `/api/v1/journal/weekly-reviews` | `JOURNAL_USE` | `{isoWeek}` | `201 {review}` | `400` (a week not yet ended), `409 WEEKLY_REVIEW_EXISTS` |
| PUT | `/api/v1/journal/weekly-reviews/{isoWeek}` | `JOURNAL_USE` | `{notes, focusNextWeek, completed, version}` | `200 {review}` | `400`, `404`, `409 CONFLICT` |
| POST | `/api/v1/journal/weekly-reviews/{isoWeek}/recompute` | `JOURNAL_USE` | `{version}` | `200 {review}` | `404`, `409 WEEKLY_REVIEW_COMPLETED`, `409 CONFLICT` |

`isoWeek` is `yyyy-Www` (`2026-W50`). `figures` is JRN-10's summary for the week (count, wins, losses, win rate,
expectancy R and money, net, currency, profit factor, drawdowns); `topMistakes` up to three `{mistakeId, name, count,
totalCostR}`; `bestTrade`/`worstTrade` `{tradeId, symbol, direction, rMultiple, netResult}` or null. Method names:
`listMyWeeklyReviews`, `getMyWeeklyReview`, `createWeeklyReview`, `updateWeeklyReview`, `recomputeWeeklyReview`.

## 3. Rules and acceptance criteria

- [x] A review per ISO week (created Monday with the week's figures): the figures, top mistakes, best and worst trade links, notes, focus for next week; reminder notification; list of past reviews
- [x] The week runs Monday 00:00 to the next Monday 00:00 in the member's time zone (`MemberTimeZones`); its trades are the `CLOSED` trades entered in it, computed with JRN-10's `TradeStatistics` (derived)
- [x] Job `journal.weekly-review` (decision 25): hourly by `platform.journal.weekly-review-cron` (tests disable it), `@SchedulerLock(name = "journal.weekly-review")`, batches of 200 members; it creates the previous week's review for each member whose local time has passed Monday 06:00 and who has such a trade in that week; `weekly_reviews_user_week_uq` makes a second run or two instances create nothing more; each creation writes `journal.weekly-review.due` (v1, payload `reviewId`, `userId`, `isoWeek`) in its own transaction (derived)
- [x] Figures, top mistakes (by count, ties by total cost then name) and best/worst trade (by R, then by net when no trade has R) are a snapshot taken at creation; "Recompute" refreshes them until the review is completed (`409 WEEKLY_REVIEW_COMPLETED` after); notes and focus ≤ 4 000 plain text each; `completed: true` sets `completed_at`, `false` clears it (derived)
- [x] The member may create the review of any ended week by hand (a week not ended in their zone → `400 VALIDATION_FAILED`; an existing one → `409 WEEKLY_REVIEW_EXISTS`); no reminder for those (derived)
- [x] B notification: subscriber `notification.weekly-review-due` writes one `WEEKLY_REVIEW_DUE` notification "Your weekly review for <isoWeek> is ready" with the link `/journal/reviews/<isoWeek>`; a second delivery writes nothing (derived)
- [x] Tests: ISO week bounds across a year change (2026-W53 runs from 2026-12-28 to 2027-01-03, 2027-W01 starts 2027-01-04; 2027-W53 does not exist) and in `America/Los_Angeles` and `Asia/Ho_Chi_Minh`; the job with a fixed `Clock` before and after local Monday 06:00; a second run creates nothing; another member's review → `404`, also for an Administrator's token; reviews in the data export and the account deletion (derived)

## 4. Data and events

DATABASE §7 `weekly_reviews` (S, V): `user_id`, `iso_week` (`CHAR(8)`), `week_start`, `week_end` (instants),
`figures JSONB`, `top_mistakes JSONB`, `best_trade_id`, `worst_trade_id` (plain UUIDs, a deleted trade shows as gone),
`notes`, `focus_next_week`, `completed_at`; `weekly_reviews_user_week_uq`, check on the week format. Migration
`V202612131500__journal_weekly_reviews.sql`. Package `journal.weeklyreview` (`IsoWeek` value object, `WeeklyReviewJob`).
Event `journal.weekly-review.due` (v1), ARCHITECTURE §6.4; job row ARCHITECTURE §11. Notification:
`notification.inapp.infrastructure.WeeklyReviewDueSubscriber`.

## 5. Security

`JOURNAL_USE`; `user_id = :sub`. The event carries ids and the week only (decision 27). Not audited.

## 6. Frontend

Journal chunk: `/journal/reviews` (list with week, trades, total R, completed badge, "Review a past week" picker) and
`/journal/reviews/:isoWeek` (figure tiles, top mistakes, best and worst trade links, notes and focus text areas, Complete,
Recompute while open). Menu entry "Weekly reviews"; `/journal` home shows the latest open review. Tests: the page renders
the snapshot, Recompute is hidden once completed.

## 7. Result

Built in slices A (journal), B (notification) and C (frontend).

- **A.** Migration `V202612131500__journal_weekly_reviews.sql` (`journal.weekly_reviews`, the unique week, checks on the
  week format, the bounds, `figures` an object and `top_mistakes` an array of at most 3). Package `journal.weeklyreview`:
  `domain` (`IsoWeek` with `at`, `dueAt` (the previous week once local Monday 06:00 has passed), `start`/`end` in a
  zone, `weeksIn`; `WeekFigures` from `TradeStatistics`, with `totalR` the last Equity-curve point; `WeekSnapshot` with
  the top 3 of `byMistake` and the best and worst Trade; the `WeeklyReview` aggregate with `edit`, `recompute`;
  `ReviewNotes`), `application` (`WeeklyReviews` with `JOURNAL_USE`: list, get, create a past week, update with the
  version, recompute; `WeeklyReviewCreation.createDue` (insert `ON CONFLICT DO NOTHING` and the outbox row
  `journal.weekly-review.due` v1 in one transaction per member); `DueWeeklyReviews` (members with a closed Trade in the
  last 15 days, by `user_id` in batches of 200, zones per batch from `MemberTimeZones`); `WeeklyReviewExport`,
  `WeeklyReviewErasure`; `WeeklyReviewErrorCode` `WEEKLY_REVIEW_NOT_FOUND` 404, `WEEKLY_REVIEW_EXISTS` 409,
  `WEEKLY_REVIEW_COMPLETED` 409), `infrastructure` (`JdbcWeeklyReviewStore`, `WeeklyReviewJob` at minute 7 of every hour,
  UTC, `@SchedulerLock(name = "journal.weekly-review")`), `api` (`WeeklyReviewController` under
  `/api/v1/journal/weekly-reviews`, `private, no-store`). `JournalDataExporter` adds `weeklyReviews`;
  `JournalAccountDeletion` erases them after the rule alerts. `platform.journal.weekly-review-cron` in `application.yml`
  (`-` in the test properties).
- **B.** `notification.inapp.infrastructure.WeeklyReviewDueSubscriber` (`notification.weekly-review-due`): one
  `WEEKLY_REVIEW_DUE` per event through `Notifications.notify`, the title from `NotificationTitle.weeklyReviewDue`, which
  refuses a malformed week; the link `/journal/reviews/<isoWeek>`.
- **C.** `features/journal/weeklyReviews/` (`api.ts`, `types.ts`, `schemas.ts`, `WeeklyReviewsPage` on
  `/journal/reviews` with the table and "Review a past week", `WeeklyReviewPage` on `/journal/reviews/:isoWeek` with
  JRN-10's `KpiTiles`, the best and worst Trade cards, top mistakes, Notes, Focus for next week, Save, Complete or Reopen,
  and Recompute while open); menu entry "Weekly reviews" after "Analytics"; `/journal` links the latest review while it
  is open; three lines in `errorMessages.ts`; `api.ts` regenerated.
- **Tests.** `IsoWeekTest` (13: 2026-W53 and 2027-W01, 2027 without W53, `America/Los_Angeles`, `Asia/Ho_Chi_Minh`, a DST
  change, `dueAt` before and after Monday 06:00), `WeekSnapshotTest` (7), `WeeklyReviewTest` (6), `WeeklyReviewsTest`
  (16), `WeeklyReviewsIT` (9: the job with a fixed `Clock` before and after 06:00 UTC and for a member in
  `America/Los_Angeles`, the outbox row, a second run creates nothing, create/list/get/update/recompute with validation
  and conflicts, another member's review and an Administrator's token → 404, a deleted best Trade shows as gone, export
  and deletion), `JournalDataExporterTest`, `DataExportIT`, `WeeklyReviewDueSubscriberTest` (3) and `IT` (1, a second
  delivery writes nothing). Frontend: `WeeklyReviewPage.test.tsx` (the snapshot, Complete sends the version, Recompute
  hidden and Reopen shown once completed, Recompute sends the version), `WeeklyReviewsPage.test.tsx`, `schemas.test.ts`,
  `JournalHomePage.test.tsx` (the open review link).
- **Checks run.** `./mvnw clean verify -Dmodule=journal` (217 integration tests, BUILD SUCCESS with the JaCoCo check),
  `-Dmodule=notification` and `-Dmodule=identity` (all tests green), `spotless:check`; `sh scripts/gen-api.sh`;
  frontend `format:check`, `lint` (one existing warning in `LineChart.tsx`), `typecheck`, `test` (165 files, 888
  tests), `build` with `check-bundles`. All green.

Decisions taken in the build:

- The job looks for candidates among members with a closed Trade entered in the last 15 days (enough for any zone and a
  missed run), pages them by `user_id` and skips a week that already has a review before computing anything.
- The job writes as actor `system`; a manual creation writes no event and no reminder.
- Best and worst are the same Trade in a week with one Trade; ties by R are broken by net result, then id.
- Recompute uses the stored week bounds, not the member's current zone.
- `bestTrade` and `worstTrade` carry `gone: true` (other fields null) when the Trade was deleted; null when the week has
  no such Trade.
- The OpenAPI schemas of the nested records are named `WeeklyReviewFigures`, `WeeklyReviewTopMistake` and
  `WeeklyReviewTrade` so they do not clash with JRN-10's.
- `KpiTiles` takes `KpiFigures` (JRN-10's `Analytics` without the breakdowns), so both pages share it.
- "Review a past week" is a native week input (`2026-W50`); browsers without one show a text field with the same format
  check.

Deviations: the event type `journal.weekly-review.due` is not a past-tense verb (ARCHITECTURE §6.4 already named it);
`ModuleSqlBoundaryTest` now accepts `due` beside `ready` as an event-type verb, so the notification subscriber may name
the type.
