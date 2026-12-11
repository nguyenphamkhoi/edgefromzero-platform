# JRN-08 — Review after the trade

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend; content facade read only) |
| Status | Planned |
| Depends on | JRN-06, JRN-09 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-08 |

Slices: A journal · C frontend. Migration prefix `V2026121309`.

## 1. Goal

After a trade closes, the member writes its Review: whether the plan was followed, the mistakes made and their cost,
how they felt, what went well, the lesson, and a link to a blog lesson; closed trades without a review wait in a "to
review" list.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/trades/{id}/review` | `JOURNAL_USE` | — | `200 {planFollowed, mistakes:[{mistakeId, group, name, costR}], emotionsAfter, emotionAfterIntensity, wentWell, lesson, lessonPost:{id, slug, title}\|null, lessonPostUnavailable, reviewedAt}`; empty fields and `reviewedAt` null when none | `404 TRADE_NOT_FOUND` |
| PUT | `/api/v1/journal/trades/{id}/review` | `JOURNAL_USE` | `{planFollowed, mistakes:[{mistakeId, costR?}], emotionsAfter, emotionAfterIntensity?, wentWell, lesson, lessonPostId?}` | `200 {review}` | `400 VALIDATION_FAILED`, `404 TRADE_NOT_FOUND`, `404 MISTAKE_NOT_FOUND`, `404 LESSON_POST_NOT_FOUND`, `409 TRADE_NOT_CLOSED`, `409 MISTAKE_RETIRED` |
| GET | `/api/v1/journal/trades?toReview=true&…` | `JOURNAL_USE` | JRN-02's filter plus `toReview` | `200` page of closed trades without a review, oldest close first | `400` |

`planFollowed` is `YES`, `PARTLY` or `NO`. Method names: `getTradeReview`, `saveTradeReview` (the list keeps
`listMyTrades`).

## 3. Rules and acceptance criteria

- [ ] Plan followed (yes / partly / no), mistakes (JRN-09), emotion after, what went well, lesson, link to a blog lesson (post picker over published posts), entry and exit images side by side; a closed trade without a review is listed as "to review"
- [ ] A review only for a `CLOSED` trade (`409 TRADE_NOT_CLOSED`); one per trade, replaced as a whole by PUT; `reviewed_at` the first save's time from the `Clock`, kept on later saves (derived)
- [ ] (hand-over from JRN-09) the review's mistakes are written by `TradeMistakes.replace` in the review's transaction, with the same rules (≤ 20, cost 0–100 R, `409 MISTAKE_RETIRED`) (derived)
- [ ] `planFollowed` required; went well and lesson ≤ 2 000 plain text each; emotions after from the fixed list (decision 17) with intensity 1–5 when any is chosen (derived)
- [ ] Lesson post (decision 22): `lessonPostId` must be a Published post by `content.facade.PostDirectory.findPublishedByIds` (`404 LESSON_POST_NOT_FOUND` otherwise); stored as a plain UUID (no foreign key, B1); on read, one batched facade call per request; a post no longer published gives `lessonPost: null, lessonPostUnavailable: true` (derived)
- [ ] "To review" (decision 22) = `CLOSED` and no `trade_reviews` row; `toReview=true` on the trade list (oldest close first); `/journal` shows the count and the first five (derived)
- [ ] Another member's trade → `404`, also for an Administrator's token; reviews are in the data export (with the post id) and the account deletion (derived)

## 4. Data and events

DATABASE §7 `trade_reviews`: `trade_id` primary key, `user_id`, `plan_followed`, `emotions_after JSONB`,
`emotion_after_intensity`, `went_well`, `lesson`, `lesson_post_id` (content post, no foreign key), `reviewed_at`,
`created_at`, `updated_at`; foreign key (`trade_id`, `user_id`) → `trades` `ON DELETE CASCADE`; checks on
`plan_followed` and intensity. Migration `V202612130900__journal_trade_reviews.sql`. Package `journal.review`. Facade
read: `content.facade.PostDirectory.findPublishedByIds`. No event.

## 5. Security

`JOURNAL_USE`; `user_id = :sub`. Only the post id leaves the module, as a facade argument (B7 allows the owner's
request). Texts plain text. Not audited.

## 6. Frontend

Journal chunk: tab "Review" on `/journal/trades/:id` for a closed trade (plan followed radio, `TradeMistakesField`
moved here from the trade page, emotion chips with intensity, went well, lesson, `LessonPostPicker` searching
`/api/v1/public/search?q=` posts only, "no longer published" note); above the form the `AT_ENTRY` and `AT_EXIT` images
side by side (first of each stage, a picker when there are more, blob loading of JRN-06). `/journal` home: "To review
(n)" with the first five and a link to `/journal/trades?toReview=true`; the trade list shows a "to review" badge. Tests:
the tab is absent for an open trade, the picker stores the id, the images sit side by side.

## 7. Result
