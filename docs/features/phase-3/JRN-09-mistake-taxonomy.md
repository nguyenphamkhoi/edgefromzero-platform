# JRN-09 — Mistake taxonomy

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Planned |
| Depends on | JRN-02 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-09 |

Slices: A journal · C frontend. Migration prefix `V2026121307`.

## 1. Goal

A member keeps a list of Mistakes in four groups, starting from a default list, and marks the mistakes made on a trade,
each with its estimated cost in R; analytics later count them.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/mistakes?includeRetired=false` | `JOURNAL_USE` | — | `200 [{id, group, name, isDefault, retired, mergedIntoId, tradeCount}]` by group, then name; seeds the defaults first | — |
| POST | `/api/v1/journal/mistakes` | `JOURNAL_USE` | `{group, name}` | `201 {mistake}` | `400 VALIDATION_FAILED`, `409 MISTAKE_NAME_TAKEN` |
| PUT | `/api/v1/journal/mistakes/{id}` | `JOURNAL_USE` | `{group, name, retired}` | `200 {mistake}` | `400`, `404 MISTAKE_NOT_FOUND`, `409 MISTAKE_NAME_TAKEN`, `409 MISTAKE_MERGED` |
| POST | `/api/v1/journal/mistakes/{id}/merge` | `JOURNAL_USE` | `{targetId}` | `200 {movedTrades}` | `404 MISTAKE_NOT_FOUND`, `409 MISTAKE_MERGE_INVALID` |
| GET | `/api/v1/journal/trades/{id}/mistakes` | `JOURNAL_USE` | — | `200 [{mistakeId, group, name, costR}]` | `404 TRADE_NOT_FOUND` |
| PUT | `/api/v1/journal/trades/{id}/mistakes` | `JOURNAL_USE` | `{items:[{mistakeId, costR?}]}` | `200 [{…}]` | `400`, `404 TRADE_NOT_FOUND`, `404 MISTAKE_NOT_FOUND`, `409 MISTAKE_RETIRED` |

`group` is `PLAN`, `EXECUTION`, `RISK` or `PSYCHOLOGY`. Method names: `listMyMistakes`, `createMistake`,
`updateMistake`, `mergeMistake`, `listTradeMistakes`, `replaceTradeMistakes`.

## 3. Rules and acceptance criteria

- [ ] Default mistakes in four groups (plan, execution, risk, psychology: e.g. moved stop-loss, entered before confirmation, oversized, revenge trade, FOMO entry, early exit); custom mistakes; merge and retire; each mistake on a trade can carry its estimated cost in R
- [ ] Defaults, copied once into the member's own rows on first read (decision 6), with `seed_key`: PLAN "Traded outside my setups", "Ignored the higher-timeframe context", "No invalidation defined"; EXECUTION "Entered before confirmation", "Early exit", "Moved stop-loss", "Late entry (chased)"; RISK "Oversized", "No stop-loss at entry", "Widened the stop-loss"; PSYCHOLOGY "Revenge trade", "FOMO entry", "Overtrading", "Hesitated on a valid setup" (derived)
- [ ] Name 2–60 after trimming, unique per member case-insensitively (`mistakes_user_name_uq` on `lower(name)` → `409 MISTAKE_NAME_TAKEN`); defaults can be renamed, regrouped and retired like custom ones (derived)
- [ ] Merge (decision 21): source and target the member's own, different, both not retired → the source's `trade_mistakes` rows move to the target in one transaction (a trade with both keeps one row, costs added, null counting as 0 only when the other is set); the source becomes retired with `merged_into_id`; otherwise `409 MISTAKE_MERGE_INVALID`; a merged mistake cannot be un-retired (`409 MISTAKE_MERGED`) (derived)
- [ ] A retired mistake stays on the trades that have it and is listed with `includeRetired=true`; adding it to a trade where it is not yet → `409 MISTAKE_RETIRED` (derived)
- [ ] On a trade: at most 20 mistakes, no duplicates; `costR` ≥ 0 and ≤ 100 with at most 4 decimals, or null; the PUT replaces the set; any status (derived)
- [ ] `TradeMistakes.replace(userId, tradeId, items)` is the one application method that writes `trade_mistakes`, so JRN-08's review calls it in its own transaction (hand-over to JRN-08) (derived)
- [ ] Another member's mistake or trade → `404`, also for an Administrator's token; mistakes and trade mistakes are in the data export and the account deletion (derived)

## 4. Data and events

DATABASE §7 `mistakes` (S): `user_id`, `group` (column `mistake_group`, `group` being a reserved word), `name`,
`seed_key` (null for a custom one), `retired`, `merged_into_id` (foreign key with `user_id`); `mistakes_user_name_uq`,
`mistakes_user_seed_uq` (partial, where `seed_key` is set), `mistakes_id_user_uq`, `mistakes_group_chk`.
`trade_mistakes`: (`trade_id`, `mistake_id`) primary key, `user_id`, `cost_r NUMERIC(10,4)`, `created_at`; foreign keys
with `user_id` to `trades` (`ON DELETE CASCADE`) and `mistakes`; index (`mistake_id`). Migration
`V202612130700__journal_mistakes.sql`. Package `journal.mistake`. No event.

## 5. Security

`JOURNAL_USE`; `user_id = :sub`. Names plain text. Not audited.

## 6. Frontend

Journal chunk: `/journal/mistakes` (four group columns, default badge, trade counts, create, rename, regroup, retire,
"Merge into…" dialog listing the active mistakes; "Show retired"); `TradeMistakesField` (grouped picker with a cost-in-R
input per chosen mistake), shown on the trade page until JRN-08 moves it into the review form. Menu entry "Mistakes".
Tests: the merge dialog excludes the source and retired ones, the cost input accepts 4 decimals.

## 7. Result
