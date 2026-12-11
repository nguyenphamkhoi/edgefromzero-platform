# JRN-11 — Weekly review

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ notification subscriber, frontend) |
| Status | Planned |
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

- [ ] A review per ISO week (created Monday with the week's figures): the figures, top mistakes, best and worst trade links, notes, focus for next week; reminder notification; list of past reviews
- [ ] The week runs Monday 00:00 to the next Monday 00:00 in the member's time zone (`MemberTimeZones`); its trades are the `CLOSED` trades entered in it, computed with JRN-10's `TradeStatistics` (derived)
- [ ] Job `journal.weekly-review` (decision 25): hourly by `platform.journal.weekly-review-cron` (tests disable it), `@SchedulerLock(name = "journal.weekly-review")`, batches of 200 members; it creates the previous week's review for each member whose local time has passed Monday 06:00 and who has such a trade in that week; `weekly_reviews_user_week_uq` makes a second run or two instances create nothing more; each creation writes `journal.weekly-review.due` (v1, payload `reviewId`, `userId`, `isoWeek`) in its own transaction (derived)
- [ ] Figures, top mistakes (by count, ties by total cost then name) and best/worst trade (by R, then by net when no trade has R) are a snapshot taken at creation; "Recompute" refreshes them until the review is completed (`409 WEEKLY_REVIEW_COMPLETED` after); notes and focus ≤ 4 000 plain text each; `completed: true` sets `completed_at`, `false` clears it (derived)
- [ ] The member may create the review of any ended week by hand (a week not ended in their zone → `400 VALIDATION_FAILED`; an existing one → `409 WEEKLY_REVIEW_EXISTS`); no reminder for those (derived)
- [ ] B notification: subscriber `notification.weekly-review-due` writes one `WEEKLY_REVIEW_DUE` notification "Your weekly review for <isoWeek> is ready" with the link `/journal/reviews/<isoWeek>`; a second delivery writes nothing (derived)
- [ ] Tests: ISO week bounds across a year change (2026-W53 runs from 2026-12-28 to 2027-01-03, 2027-W01 starts 2027-01-04; 2027-W53 does not exist) and in `America/Los_Angeles` and `Asia/Ho_Chi_Minh`; the job with a fixed `Clock` before and after local Monday 06:00; a second run creates nothing; another member's review → `404`, also for an Administrator's token; reviews in the data export and the account deletion (derived)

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
