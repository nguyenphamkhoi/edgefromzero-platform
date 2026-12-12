# JRN-09 — Mistake taxonomy

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Done |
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
| POST | `/api/v1/journal/mistakes` | `JOURNAL_USE` | `{group, name}` | `201 {mistake}` | `400 VALIDATION_FAILED`, `409 MISTAKE_NAME_TAKEN`, `409 MISTAKE_LIMIT_REACHED` (200 per member, §7) |
| PUT | `/api/v1/journal/mistakes/{id}` | `JOURNAL_USE` | `{group, name, retired}` | `200 {mistake}` | `400`, `404 MISTAKE_NOT_FOUND`, `409 MISTAKE_NAME_TAKEN`, `409 MISTAKE_MERGED` |
| POST | `/api/v1/journal/mistakes/{id}/merge` | `JOURNAL_USE` | `{targetId}` | `200 {movedTrades}` | `404 MISTAKE_NOT_FOUND`, `409 MISTAKE_MERGE_INVALID` |
| GET | `/api/v1/journal/trades/{id}/mistakes` | `JOURNAL_USE` | — | `200 [{mistakeId, group, name, costR}]` | `404 TRADE_NOT_FOUND` |
| PUT | `/api/v1/journal/trades/{id}/mistakes` | `JOURNAL_USE` | `{items:[{mistakeId, costR?}]}` | `200 [{…}]` | `400`, `404 TRADE_NOT_FOUND`, `404 MISTAKE_NOT_FOUND`, `409 MISTAKE_RETIRED` |

`group` is `PLAN`, `EXECUTION`, `RISK` or `PSYCHOLOGY`. Method names: `listMyMistakes`, `createMistake`,
`updateMistake`, `mergeMistake`, `listTradeMistakes`, `replaceTradeMistakes`.

## 3. Rules and acceptance criteria

- [x] Default mistakes in four groups (plan, execution, risk, psychology: e.g. moved stop-loss, entered before confirmation, oversized, revenge trade, FOMO entry, early exit); custom mistakes; merge and retire; each mistake on a trade can carry its estimated cost in R
- [x] Defaults, copied once into the member's own rows on first read (decision 6), with `seed_key`: PLAN "Traded outside my setups", "Ignored the higher-timeframe context", "No invalidation defined"; EXECUTION "Entered before confirmation", "Early exit", "Moved stop-loss", "Late entry (chased)"; RISK "Oversized", "No stop-loss at entry", "Widened the stop-loss"; PSYCHOLOGY "Revenge trade", "FOMO entry", "Overtrading", "Hesitated on a valid setup" (derived)
- [x] Name 2–60 after trimming, unique per member case-insensitively (`mistakes_user_name_uq` on `lower(name)` → `409 MISTAKE_NAME_TAKEN`); defaults can be renamed, regrouped and retired like custom ones (derived)
- [x] Merge (decision 21): source and target the member's own, different, both not retired → the source's `trade_mistakes` rows move to the target in one transaction (a trade with both keeps one row, costs added, null counting as 0 only when the other is set); the source becomes retired with `merged_into_id`; otherwise `409 MISTAKE_MERGE_INVALID`; a merged mistake cannot be un-retired (`409 MISTAKE_MERGED`) (derived)
- [x] A retired mistake stays on the trades that have it and is listed with `includeRetired=true`; adding it to a trade where it is not yet → `409 MISTAKE_RETIRED` (derived)
- [x] On a trade: at most 20 mistakes, no duplicates; `costR` ≥ 0 and ≤ 100 with at most 4 decimals, or null; the PUT replaces the set; any status (derived)
- [x] `TradeMistakes.replace(userId, tradeId, items)` is the one application method that writes `trade_mistakes`, so JRN-08's review calls it in its own transaction (hand-over to JRN-08) (derived)
- [x] Another member's mistake or trade → `404`, also for an Administrator's token; mistakes and trade mistakes are in the data export and the account deletion (derived)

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

### Slice A (journal backend) — built

Files: migration `journal/V202612130700__journal_mistakes.sql`; package `journal.mistake`: `domain` (`Mistake`,
`MistakeDetails`, `MistakeGroup`, `DefaultMistake`, `DefaultMistakes`, `ChosenMistake`, `MistakeRejectedException`,
`MistakeMergedException`, `MistakeMergeInvalidException`), `application` (`MyMistakes`, `TradeMistakes`,
`MistakeDefaults`, `MistakeStore`, `TradeMistakeStore`, `MistakeView`, `TradeMistakeView`, `TradeMistakeItem`,
`MergeResult`, `ExportedMistake`, `MistakeExport`, `MistakeErasure`, `MistakeErrorCode`, `MistakeNameTakenException`),
`infrastructure` (`JdbcMistakeStore`, `JdbcTradeMistakeStore`, `MistakeConfig`), `api` (`MistakeController`,
`TradeMistakeController`, `MistakeRequests`); one line each in `JournalDataExporter` (`"mistakes"`) and
`JournalAccountDeletion` (`mistakes.eraseOf`, above the Trades: `trade_mistakes`, then `mistakes`); tests
`MistakeDetailsTest`, `MistakeTest`, `ChosenMistakeTest`, `MyMistakesTest`, `TradeMistakesTest` (on `FakeMistakeStore`),
`MistakesIT` (18 cases), `JournalDataExporterTest` adjusted; `docs/DATABASE.md` (both rows), `docs/GLOSSARY.md`
(Mistake). No event, no job, no environment variable, no audit (decision 30).

API as §2, operation ids as §2. Error codes `MISTAKE_NOT_FOUND` (404), `MISTAKE_NAME_TAKEN`, `MISTAKE_MERGED`,
`MISTAKE_MERGE_INVALID`, `MISTAKE_RETIRED`, `MISTAKE_LIMIT_REACHED` (409), plus `TRADE_NOT_FOUND` and
`VALIDATION_FAILED`. Every answer is `Cache-Control: private, no-store`. `costR` travels as a decimal string (like every
journal number), `null` when not estimated.

Decisions taken (closest to the documents):

- Seeding: on the list read, when the member has no copy of any default (`seed_key` set), the 14 defaults are inserted
  with `ON CONFLICT DO NOTHING`, so concurrent first reads copy each once and a custom Mistake created before the first
  read keeps its name (that default is skipped). Seed keys are fixed strings (`risk-oversized`, …).
- No `version` column (DATABASE lists `mistakes` as S only and the PUT has no version): edits are last-write-wins under a
  row lock (`FOR NO KEY UPDATE`).
- The target of a merge that is unknown or another member's answers `404 MISTAKE_NOT_FOUND` (the 404 rule for another
  member's row); the same Mistake or a retired side is `409 MISTAKE_MERGE_INVALID`. A merged Mistake may still be renamed
  or regrouped while retired; only making it active is `409 MISTAKE_MERGED`. `movedTrades` counts the Trades the source
  was on.
- Merge cost sum: null + null = null, null + x = x, capped at 100 R so the stored row stays within the PUT's limit
  (a capped sum is the one loss; recorded deviation from "costs added").
- Deviation: at most 200 Mistakes per member, retired ones included (`409 MISTAKE_LIMIT_REACHED`, new code), because the
  list is one unpaginated array as §2 asks and CODING_RULES wants every list bounded.
- Deviation: `TradeMistakeView` also carries `retired`, so the picker can show a retired Mistake that stays on the Trade.
- Concurrency: `replace` locks the Trade row (`FOR NO KEY UPDATE`) and share-locks the chosen Mistakes; merge and edit
  lock the Mistake rows, so a Mistake merged or retired at the same moment is read after that change commits. A kept row
  keeps its `created_at` (upsert, not delete-all).
- Validation order: items (400) before the Trade (404) before the Mistakes (404) before retired (409).

Hand-over to JRN-08: `TradeMistakes.replace(member, tradeId, items)` is the one writer of `trade_mistakes`; it is
`@Transactional` (REQUIRED), so it joins the review's transaction, and carries `@PreAuthorize('JOURNAL_USE')`.
`TradeMistakes.listTradeMistakes` reads them. For JRN-10/11/12: `trade_mistakes.cost_r` null means "not estimated".

### Slice C (frontend) — built

`features/journal/mistakes/` (`api.ts` with `mistakesKeys` and `useMistakes`, `useCreateMistake`, `useUpdateMistake`,
`useMergeMistake`, `useTradeMistakes`, `useReplaceTradeMistakes`; `types.ts`; `schemas.ts` with `mistakeSchema`,
`tradeMistakesSchema`, `pickerMistakes`, `mergeTargets`, `toChoices`, `toReplaceRequest`), `pages/MistakesPage.tsx`
(`/journal/mistakes`: four group cards, Default/Retired/Merged badges, trade counts, New/Add per group, Edit for rename
and regroup, Retire/Reactivate, "Merge into…" dialog offering the active Mistakes other than the source, "Show retired"
switch), `components/MistakeDialog.tsx`, `components/MergeMistakeDialog.tsx`, `components/TradeMistakesField.tsx` (a
controlled `value`/`onChange` field for a react-hook-form `Controller`: checkboxes by group, a cost-in-R input per
chosen Mistake, per-item cost errors) and `components/TradeMistakesPanel.tsx` (loads the Trade's Mistakes and the
active list, saves the set). Wiring: route `mistakes` in `app/groups/journal.tsx`, menu entry "Mistakes" in
`journalMenu.ts`, a "Mistakes" tab on `TradePage` (rendered when opened), six lines in `errorMessages.ts`. Tests:
`schemas.test.ts` (cost accepts 4 decimals, refuses 5, > 100, negative; duplicates and > 20; picker; merge targets),
`MistakesPage.test.tsx` (columns and badges; the merge dialog excludes the source and the retired ones and posts the
target; create; retire and the name-taken refusal), `TradeMistakesPanel.test.tsx` (stored state, 4-decimal cost
saved, 5-decimal cost refused, server refusal).

Hand-over to JRN-08: place `TradeMistakesField` in the review form with `tradeMistakesSchema` as the field's schema,
`pickerMistakes(active, stored)` for its options and `toReplaceRequest` for the call, then remove the "Mistakes" tab
(`TradeMistakesPanel`) from `TradePage`.

### Checks

- `(cd backend && ./mvnw -B clean verify -Dmodule=journal)`: BUILD SUCCESS, 207 unit tests and 93 integration tests,
  0 failures (MistakesIT 18).
- `./mvnw spotless:apply && ./mvnw spotless:check`: BUILD SUCCESS. `sh scripts/gen-api.sh`: done (OpenApiDocumentIT
  green).
- Frontend: `format:check`, `lint`, `typecheck` clean; `test` 797 tests, 5 forum tests timed out under parallel load
  and passed when run again (28/28); `build` with the bundle check ok.

### Phase close

- `GET` and `PUT /api/v1/journal/trades/{id}/mistakes` stay as §2 specifies (a documented part of the API; the
  integration tests of JRN-10 and JRN-12 set up Trade Mistakes through the `PUT`), but the SPA no longer calls them since
  JRN-08 writes the Mistakes with the Review: the unused hooks `useTradeMistakes` and `useReplaceTradeMistakes` and their
  query key were removed from `features/journal/mistakes/api.ts`.
- `409 MISTAKE_LIMIT_REACHED` added to the `POST` row of §2.
