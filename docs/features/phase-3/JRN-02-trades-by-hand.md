# JRN-02 — Trades by hand

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Done |
| Depends on | JRN-01, JRN-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-02 |

Slices: A journal · C frontend. Migration prefix `V2026121303`.

## 1. Goal

A member records a trade by hand at any stage (planned, open or closed), with partial exits, and sees its computed
results and its plan next to its execution. This feature builds the `trades` table and the trade filter every later
feature uses.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/trades?accountId&instrumentId&setupId&status&tag&from&to&page&size` | `JOURNAL_USE` | — | `200 {items:[{id, accountId, accountName, symbol, direction, status, openedAt, closedAt, size, netResult, currency, rMultiple, setupName, tags}], page, size, total}`, newest entry first (`coalesce(opened_at, created_at) DESC, id`) | `400 VALIDATION_FAILED` |
| POST | `/api/v1/journal/trades` | `JOURNAL_USE` | `{accountId, instrumentId, setupId?, direction, status, timeframe?, planned:{entry, sl, tp, size}?, openedAt?, entryPrice?, size?, initialSl?, initialTp?, finalSl?, finalTp?, exits:[{exitedAt, price, size, result?}], commission, swap, tags}` | `201 {trade}` | `400`, `404 TRADING_ACCOUNT_NOT_FOUND`, `404 INSTRUMENT_NOT_FOUND`, `404 SETUP_NOT_FOUND`, `409 ACCOUNT_ARCHIVED`, `409 SETUP_RETIRED`, `409 TRADE_EXITS_INVALID` |
| GET | `/api/v1/journal/trades/{id}` | `JOURNAL_USE` | — | `200 {trade}`: every field, `grossResult`, `netResult`, `initialRisk`, `rMultiple`, `durationSeconds`, `currency`, `planVsExecution {entry, sl, tp, size: {planned, actual}}`, `exits`, `tags`, `version` | `404 TRADE_NOT_FOUND` |
| PUT | `/api/v1/journal/trades/{id}` | `JOURNAL_USE` | the create fields without `status` and `exits`, plus `version` | `200 {trade}` | `400`, `404`, `409 CONFLICT`, `409 SETUP_RETIRED` (a newly chosen one) |
| POST | `/api/v1/journal/trades/{id}/open` | `JOURNAL_USE` | `{openedAt, entryPrice, size, initialSl?, initialTp?, version}` | `200 {trade}` (`OPEN`) | `400`, `404`, `409 TRADE_TRANSITION_INVALID`, `409 CONFLICT` |
| PUT | `/api/v1/journal/trades/{id}/exits` | `JOURNAL_USE` | `{exits:[{exitedAt, price, size, result?}], version}` | `200 {trade}` (status derived) | `400`, `404`, `409 TRADE_EXITS_INVALID`, `409 TRADE_TRANSITION_INVALID`, `409 CONFLICT` |
| POST | `/api/v1/journal/trades/{id}/cancel` | `JOURNAL_USE` | `{version}` | `200 {trade}` (`CANCELLED`) | `404`, `409 TRADE_TRANSITION_INVALID` |
| DELETE | `/api/v1/journal/trades/{id}` | `JOURNAL_USE` | — | `204` | `404 TRADE_NOT_FOUND` |

`direction` `LONG`/`SHORT`; `status` on create `PLANNED`/`OPEN`/`CLOSED`; `timeframe` one of the setup timeframes' list
(JRN-04). Method names: `listMyTrades`, `createTrade`, `getMyTrade`, `updateTrade`, `openTrade`, `replaceTradeExits`,
`cancelTrade`, `deleteTrade`.

## 3. Rules and acceptance criteria

- [x] Create a trade as planned, open or closed: account, instrument, direction, entry time and price, size, initial SL and TP, final SL and TP, one or more exits (partial), commission, swap; computed gross and net result, initial risk, R-multiple (null without an initial SL), duration; plan vs execution shown side by side (planned entry/SL/TP/size vs actual); state rules `PLANNED` → `OPEN` → `CLOSED`, `PLANNED` → `CANCELLED`; money in the account currency with `NUMERIC`, never floating point
- [x] A `PLANNED` trade needs the planned entry, SL and size (TP optional) and no execution fields; an `OPEN` or `CLOSED` trade needs entry time, entry price and size; `CLOSED` needs exits whose sizes sum to the size; prices > 0 with at most the instrument's digits; sizes > 0 with at most 4 decimals; commission and swap signed, at most 4 decimals; `400 VALIDATION_FAILED` otherwise (derived)
- [x] Status from exits (decision 9): sizes sum to the size → `CLOSED`, `closed_at` = the latest exit; less → `OPEN`; more, an exit before the entry, or a non-positive size → `409 TRADE_EXITS_INVALID`; `CLOSED` never returns to `OPEN` and `CANCELLED`, `CLOSED` take no `open` or `cancel` (`409 TRADE_TRANSITION_INVALID`); transitions only through aggregate methods (derived)
- [x] Results (decision 8): exit result = signed move / tick size × tick value × exit size unless the exit carries its own `result` (imports, or typed by the member); gross = Σ exit results; net = gross + commission + swap; initial risk = |entry − initial SL| / tick size × tick value × size; R = Σ (signed move × exit size) / (|entry − initial SL| × size), 4 decimals `HALF_UP`, null without initial SL or when it equals the entry; duration = `closed_at` − `opened_at`; recomputed and stored on every change; unit tests with hand-computed long and short cases, partial exits, an XAUUSD and a USDJPY instrument (derived)
- [x] (hand-over from JRN-04) a trade has at most one setup (`trades.setup_id`, foreign key `trades_setup_fk`); choosing a retired setup on a new trade or a changed setup → `409 SETUP_RETIRED`; a retired setup already on the trade stays; a new trade on an archived account → `409 ACCOUNT_ARCHIVED` (derived)
- [x] (hand-over from JRN-01) deleting an account or instrument with trades → `409 ACCOUNT_IN_USE` / `INSTRUMENT_IN_USE` (foreign keys `trades_account_fk`, `trades_instrument_fk` by name) (derived)
- [x] Tags (decision 10): lower-case `[a-z0-9-]` 1–30, ≤ 10, duplicates dropped; replaced as a set on create and update (derived)
- [x] `TradeFilter` (decision 11): `accountId`, `instrumentId`, `setupId`, `status`, `tag` (one), `from`/`to` (instants; the SPA turns the chosen calendar days into instants with the profile's time zone; applied to the entry time, a planned trade's `created_at`); every id of another member gives an empty page, never another member's rows (derived)
- [x] Deleting a trade deletes its exits, tags and, once later features add them, every child row and image file (after the commit) (derived)
- [x] Another member's trade answers `404` on every endpoint, also for an Administrator's token; trades, exits and tags are in the data export and the account deletion (derived)

## 4. Data and events

DATABASE §7 `trades` (S, V) with every column (decision 4): `user_id`, `account_id`, `instrument_id`, `setup_id`,
`direction`, `status`, `timeframe`, `planned_entry`, `planned_sl`, `planned_tp`, `planned_size`, `opened_at`,
`closed_at`, `entry_price`, `size`, `initial_sl`, `initial_tp`, `final_sl`, `final_tp`, `commission`, `swap`,
`gross_result`, `net_result`, `initial_risk`, `r_multiple`, `rule_flags JSONB DEFAULT '[]'`, `source`
(`MANUAL`/`IMPORT`), `import_batch_id` (foreign key added by JRN-03), `external_position_id`; foreign keys
`trades_account_fk` (`account_id`, `user_id`) → `trading_accounts (id, user_id)`, `trades_instrument_fk`,
`trades_setup_fk`; `trades_id_user_uq`; checks `trades_direction_chk`, `trades_status_chk`, `trades_closed_chk`;
indexes (`user_id`, `opened_at DESC`), (`user_id`, `closed_at DESC`), (`setup_id`), (`instrument_id`).
`trade_exits` (S): `user_id`, `trade_id`, `exited_at`, `price`, `size`, `result`, foreign key (`trade_id`, `user_id`) →
`trades` `ON DELETE CASCADE`. `trade_tags`: (`trade_id`, `tag`) primary key, `user_id`, `created_at`, index (`user_id`,
`tag`). Migration `V202612130300__journal_trades.sql`. Package `journal.trade` (`Trade` aggregate, `TradeResults`,
`TradeFilter`, `TradeStore`, `TradeErrorCode`). No event (JRN-13 adds the rule check at entry).

## 5. Security

`JOURNAL_USE`; `user_id = :sub` on every statement; the referenced account, instrument and setup are looked up with the
caller's `user_id`, so another member's id answers `404` of its kind. Optimistic locking (`version`). Not audited.

## 6. Frontend

Journal chunk: `/journal/trades` (table with filters for account, instrument, setup, status, tag and a date range; R
and net coloured by sign; link to the detail), `/journal/trades/new` (form: stage selector Planned/Open/Closed showing
the fields of that stage, exits editor with "add partial exit"), `/journal/trades/:id` (header with status, tabs
"Overview" with the plan-vs-execution table and computed figures, actions Open, Edit exits, Cancel, Delete with
confirmation). Times entered and shown in the profile's time zone. `/journal` home shows the five latest trades. Menu
entry "Trades". Tests: the stage selector shows the right fields, the exits editor refuses more than the size, the
figures render from the response.

## 7. Result

Built in slices A (journal) and C (frontend).

- **A.** Migration `V202612130300__journal_trades.sql` (`trades` with every column of DATABASE §7, `trade_exits`,
  `trade_tags`; foreign keys `trades_account_fk`, `trades_instrument_fk`, `trades_setup_fk`, each with `user_id`).
  Package `journal.trade`: `domain` (`Trade` aggregate with `plan`, `enter`, `edit`, `open`, `replaceExits`, `cancel`;
  `TradeResults` for decision 8; `TradeNumbers`, `Tags`), `application` (`TradeService`, `TradeFilter`, `TradeStore`,
  the `TradeEntryHook` / `TradeEntered` hook for JRN-13, `TradeExport`, `TradeErasure`, `TradeErrorCode`),
  `infrastructure` (`JdbcTradeStore`, `TradeFilterSql` for JRN-10/11/14), `api` (`TradeController`, eight endpoints:
  `listMyTrades`, `getMyTrade`, `createTrade`, `updateTrade`, `openTrade`, `replaceTradeExits`, `cancelTrade`,
  `deleteTrade`). `JournalDataExporter` adds `"trades"` (with exits and tags); `JournalAccountDeletion` erases the
  member's trades, exits and tags before accounts, instruments and setups.
- **C.** `features/journal/trades/` (`api.ts`, `types.ts`, `schemas.ts`, `format.ts`, components `TradeForm`,
  `ExitsEditor`, `OpenTradeDialog`, `ExitsDialog`, `TradeFilters`, `SignedValue`); pages `/journal/trades`,
  `/journal/trades/new`, `/journal/trades/:id`, `/journal/trades/:id/edit`; menu entry "Trades"; the five latest trades
  on `/journal`; five error messages.
- **Checks run.** `./mvnw clean verify -Dmodule=journal` (171 unit and boundary tests, 75 integration tests; domain and
  application line coverage 99 %), `-Dmodule=identity` (220 integration tests, the data export test), `spotless:check`;
  `sh scripts/gen-api.sh` (with `OpenApiDocumentIT`); frontend `format:check`, `lint`, `typecheck`, `test` (765 tests),
  `build` with `check-bundles.mjs`. All green.

Decisions taken in the build:

- `SETUP_RETIRED` and `ACCOUNT_ARCHIVED` live in `TradeErrorCode` (the trade raises them), not in `SetupErrorCode` /
  the account's codes. `ACCOUNT_ARCHIVED` on an edit only when the trade moves to an archived account; `SETUP_RETIRED`
  only for a newly chosen setup.
- `trade_exits.result_entered` (new column, DATABASE §7): a result the member typed survives a recomputation, a computed
  one is computed again when the entry, size or instrument changes. The exits editor leaves a computed result blank.
- Gross, net and R are stored once the trade is `CLOSED`; the initial risk once it has an entry and an initial SL. An
  open trade with partial exits shows the exits' results but no gross yet.
- At most 50 exits per trade; tags are lower-cased by the server too; `accountId` of the filter may repeat (at most 50,
  for JRN-10); `from` is inclusive, `to` exclusive; the SPA sends `to` as the start of the day after the chosen day.
- A `CANCELLED` trade can still be edited under the planned trade's rules (no execution fields).
- The trade's page has the `/journal/trades/:id/edit` page for the plan and execution; exits change only in the
  "Edit exits" dialog (`PUT …/exits`), so an edit never touches them.
- The JRN-01 and JRN-04 in-use tests on stand-in tables are replaced by real ones in `TradesIT`.
- The setup picker reads `listMySetups?active=true` through a hook of its own (`useActiveSetups`) so this feature shares no
  file with JRN-04's frontend.

Phase close: `useActiveSetups` now calls JRN-04's `useSetups('true', 0, 100)`, so the picker shares JRN-04's query cache
(its own `trade-picker` key removed).
