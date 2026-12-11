# JRN-05 — Reason for the trade

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Planned |
| Depends on | JRN-02, JRN-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-05 |

Slices: A journal · C frontend. Migration prefix `V2026121305`.

## 1. Goal

A member writes the Plan of a trade, the structured reason for taking it, and can make a complete plan compulsory
before a planned trade opens. This feature also builds the member's journal settings.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/trades/{id}/plan` | `JOURNAL_USE` | — | `200 {setupId, thesis, confluences, htfContext, rationale, invalidation, confidence, emotionsBefore, emotionBeforeIntensity, checklist:[{itemKey, itemText, answer}], complete}`; all empty when none is written | `404 TRADE_NOT_FOUND` |
| PUT | `/api/v1/journal/trades/{id}/plan` | `JOURNAL_USE` | the same fields without `complete` | `200 {plan}` | `400 VALIDATION_FAILED`, `404 TRADE_NOT_FOUND`, `404 SETUP_NOT_FOUND`, `409 SETUP_RETIRED` |
| GET | `/api/v1/journal/settings` | `JOURNAL_USE` | — | `200 {requirePlan, minutesAfterLoss, maxTradesPerDay}` (defaults when unset) | — |
| PUT | `/api/v1/journal/settings` | `JOURNAL_USE` | `{requirePlan, minutesAfterLoss, maxTradesPerDay}` | `200 {settings}` | `400 VALIDATION_FAILED` |

`answer` is `YES`, `NO` or `NA`. Method names: `getTradePlan`, `saveTradePlan`, `getJournalSettings`,
`saveJournalSettings`.

## 3. Rules and acceptance criteria

- [ ] Structured fields: setup, thesis (text), confluences (list from the setup and free items), higher-timeframe context, entry/SL/TP rationale, invalidation, confidence 1–5, emotion before (list + intensity 1–5), checklist answers; required before a planned trade becomes open when the setting "require plan" is on
- [ ] Limits: thesis, higher-timeframe context, rationale and invalidation ≤ 2 000 characters of plain text each; confluences ≤ 20 items of 1–100 characters, duplicates dropped, picked from the setup's confluences or typed (decision 18); confidence 1–5 or null; emotions from the fixed list (decision 17), no duplicates, intensity 1–5 required when an emotion is chosen; checklist ≤ 40 answers, `itemKey` ≤ 80, `itemText` ≤ 200 (the item's text when answered); `400 VALIDATION_FAILED` otherwise (derived)
- [ ] The plan's setup is the trade's `setup_id`: saving a plan with `setupId` changes the trade's setup in the same transaction (a retired setup newly chosen → `409 SETUP_RETIRED`); null clears it (derived)
- [ ] A plan can be written in every status (also after the fact on a closed or imported trade); one plan per trade, replaced as a whole by PUT (derived)
- [ ] Complete plan (decision 16) = thesis, invalidation and confidence set; with `requirePlan` on, `POST /trades/{id}/open` and creating a trade by hand as `OPEN` without a complete plan → `409 TRADE_PLAN_REQUIRED` (JRN-02's create then takes an optional `plan` object in the same request); imports and trades created as `CLOSED` are exempt; with it off nothing is checked (derived)
- [ ] Settings: one row per member, absent = `requirePlan` false, `minutesAfterLoss` 30, `maxTradesPerDay` 3; `minutesAfterLoss` 0–1440, `maxTradesPerDay` 0–100, 0 turning that rule off (used by JRN-13) (derived)
- [ ] Checklist answers are stored here with the plan, keyed by `itemKey`; the items themselves come from JRN-12 (derived)
- [ ] Another member's trade → `404`, also for an Administrator's token; plans, checklist answers and settings are in the data export and the account deletion (derived)

## 4. Data and events

DATABASE §7 `trade_plans`: `trade_id` primary key, `user_id`, `thesis`, `confluences JSONB`, `htf_context`,
`rationale`, `invalidation`, `confidence`, `emotions_before JSONB`, `emotion_before_intensity`, `created_at`,
`updated_at`; foreign key (`trade_id`, `user_id`) → `trades` `ON DELETE CASCADE`; checks on confidence and intensity.
`trade_checklist_answers`: (`trade_id`, `item_key`) primary key, `user_id`, `item_text`, `answer`, `created_at`, same
foreign key. `rule_settings`: `user_id` primary key, `require_plan`, `minutes_after_loss`, `max_trades_per_day`,
`updated_at`, checks on the ranges. Migration `V202612130500__journal_trade_plans.sql`. Packages `journal.plan`,
`journal.settings`; the require-plan check sits in the `Trade` aggregate's `open` (it receives whether a complete plan
exists and the setting). No event.

## 5. Security

`JOURNAL_USE`; `user_id = :sub`. All texts plain text, rendered as text (never `RichTextView`). Not audited.

## 6. Frontend

Journal chunk: tab "Plan" on `/journal/trades/:id` with `PlanForm` (setup picker of active setups, thesis, confluence
picker with the setup's suggestions plus free entry, higher-timeframe context, rationale, invalidation, confidence 1–5,
emotion chips with an intensity slider, a checklist slot for JRN-12); the "Open" action shows the server's
`TRADE_PLAN_REQUIRED` with a link to the Plan tab; the new-trade form gets an optional Plan section when the stage is
Open. `/journal/settings` (require plan, minutes after a loss, trades per day; the last two explained as rule alerts).
Menu entry "Settings". Tests: confluence suggestions follow the setup, the intensity is required with an emotion.

## 7. Result
