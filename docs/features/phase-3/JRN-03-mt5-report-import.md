# JRN-03 — MT5 report import

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Done |
| Depends on | JRN-02 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-03 |

Slices: A journal · C frontend. Migration prefix `V2026121304`.

## 1. Goal

A member imports the closed positions of an MT5 history report (HTML) or a CSV into one of their trading accounts, sees
the rows first in a dry run, and can undo a whole import batch.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/journal/accounts/{id}/imports` | `JOURNAL_USE` | multipart `file`; query `dryRun` (default true), `confirmAccount` (default false) | dry run `200 {format, fileName, loginMatches, counts {created, updated, refused}, rows:[{line, positionId, symbol, direction, openedAt, closedAt, volume, outcome, reason}]}`; import `201 {batch}` with the same rows | `400 VALIDATION_FAILED` (no file), `400 IMPORT_FILE_TOO_LARGE`, `400 IMPORT_FORMAT_UNKNOWN`, `400 IMPORT_LAYOUT_UNKNOWN` (detail names the missing header), `404 TRADING_ACCOUNT_NOT_FOUND`, `409 ACCOUNT_ARCHIVED`, `409 IMPORT_ACCOUNT_MISMATCH` |
| GET | `/api/v1/journal/imports?accountId&page&size` | `JOURNAL_USE` | — | `200 {items:[{id, accountId, accountName, format, fileName, createdCount, updatedCount, refusedCount, createdAt, undoneAt}], …}` newest first | `400` |
| GET | `/api/v1/journal/imports/{id}` | `JOURNAL_USE` | — | `200 {batch, rows, createdTradesWithNotes}` (how many created trades now have a plan, review or images) | `404 IMPORT_NOT_FOUND` |
| POST | `/api/v1/journal/imports/{id}/undo` | `JOURNAL_USE` | — | `200 {deletedTrades}` | `404 IMPORT_NOT_FOUND`, `409 IMPORT_ALREADY_UNDONE` |

`outcome` is `CREATE`, `UPDATE` or `REFUSED`; `format` `MT5_HTML` or `CSV`. Method names: `importTradeReport`,
`listMyImports`, `getMyImport`, `undoImport`.

## 3. Rules and acceptance criteria

- [x] ADR 0024: HTML report and CSV; dry run shows the rows first; duplicates by position id update only execution fields; server time converted with the account's offset; a report of another account's login number is refused unless confirmed; import batches listed and undoable (deletes the trades the batch created)
- [x] The format is read from the content (an HTML document with a "Positions" heading row, or a delimited text whose first line is a header), not from the file name; at most 5 MB (`400 IMPORT_FILE_TOO_LARGE`) and 5 000 data rows; jsoup for HTML, the module's own RFC 4180 reader for CSV (quoted fields, doubled quotes, `,` `;` or tab detected from the header line) (decision 13, derived)
- [x] Columns by header name, never position: HTML "Positions" table `Time`, `Position`, `Symbol`, `Type`, `Volume`, `Price`, `S / L`, `T / P`, `Time`, `Price`, `Commission`, `Swap`, `Profit` (the first `Time`/`Price` open, the second close); CSV the same names or the aliases `Open Time`, `Close Time`, `Open Price`, `Close Price`, `Position ID`, `Stop Loss`, `Take Profit`; a missing one → `400 IMPORT_LAYOUT_UNKNOWN` naming it; MT5's space thousands separator and `yyyy.MM.dd HH:mm[:ss]` times are read (decision 13, derived)
- [x] Only closed positions; `Type` `buy` → `LONG`, `sell` → `SHORT`, anything else refused with the reason; the symbol is matched to the member's instrument case-insensitively, an unknown one refuses the row ("unknown instrument"); a row with a bad number or time is refused with its line (derived)
- [x] A created trade: `source IMPORT`, `CLOSED`, the open time and price, volume as size, one exit at the close time and price with the report's `Profit` as its result, commission, swap, `final_sl`/`final_tp` from `S / L`, `T / P` (0 or empty = none), initial SL/TP empty (so R is null until the owner enters the initial SL), `external_position_id` = `Position`, `import_batch_id` (decision 13, derived)
- [x] An existing trade of the same account and position id is updated in its execution fields only (open and close times and prices, size, the exit, commission, swap, final SL/TP, results); plan, review, setup, tags, images, mistakes and the initial SL/TP are never touched; uniqueness under concurrency by `trades_account_position_uq` (derived)
- [x] Times: report time − the account's `server_utc_offset_minutes` = UTC (a report at 10:00 with offset +120 is 08:00Z); the dialog shows the offset in use (derived)
- [x] Login (decision 14): the report's "Account:" login is hashed (SHA-256 hex); no stored hash → stored on the first real import; a different hash → `409 IMPORT_ACCOUNT_MISMATCH` unless `confirmAccount=true`, which imports and keeps the stored hash; the login number is never stored, logged or returned (`loginMatches` true/false/null only) (derived)
- [x] The dry run writes nothing (no batch, no trade, no hash); the import writes the batch, its rows (`report JSONB`: line, position id, outcome, reason) and the trades in one transaction; a refused row does not stop the others (derived)
- [x] Undo (decision 15): deletes exactly the trades the batch created, with their child rows, and their image files after the commit; updated trades stay as they are; `undone_at` set; a second undo `409 IMPORT_ALREADY_UNDONE`; the batch stays listed as undone (derived)
- [x] Another member's account or batch → `404`, also for an Administrator's token; batches are in the data export and the account deletion; tests with an MT5 HTML fixture, a CSV fixture, a duplicate, a mismatched login, an unknown symbol and a missing header (derived)

## 4. Data and events

DATABASE §7 `import_batches` (S): `user_id`, `account_id` (foreign key with `user_id`), `format`, `file_name` (≤ 200,
the uploaded name, shown only to the owner), `created_count`, `updated_count`, `refused_count`, `report JSONB`,
`undone_at`. `ALTER TABLE journal.trades` adds `trades_import_batch_fk` (`import_batch_id`, `user_id`) →
`import_batches (id, user_id)` and the partial unique index `trades_account_position_uq` (`account_id`,
`external_position_id`) where `external_position_id IS NOT NULL`. Migration `V202612130400__journal_imports.sql`. Package
`journal.importing` (`Mt5HtmlReport`, `CsvReader`, `ReportRow`, `ImportTrades`). The uploaded file is not stored. No
event (JRN-13 adds the rule check of created trades).

## 5. Security

`JOURNAL_USE`; `user_id = :sub`. The HTML is parsed with jsoup only to read text (no rendering, no URL fetched). The file
name is plain text. The login number is personal data: hashed, never logged. Not audited.

## 6. Frontend

Journal chunk: on `/journal/accounts` an "Import report" action opening `ImportDialog` (file picker, the offset in use,
"Check file" → dry-run table with outcome badges and reasons, a mismatch warning with "Import anyway", "Import n
trades"); `/journal/imports` (batches with counts, undo with a confirmation that names how many created trades have
notes). Menu entry "Imports". Tests: the dialog shows the dry-run rows, the mismatch asks for confirmation, undo asks
first.

## 7. Result

Built in slices A (journal) and C (frontend).

- **A.** Migration `V202612130400__journal_imports.sql` (`import_batches`; `trades_import_batch_fk` on `trades` with
  `ON DELETE SET NULL (import_batch_id)`; the partial unique index `trades_account_position_uq`). Package
  `journal.importing`: `domain` (`ReportReader` with `Mt5HtmlReport` (jsoup) and `CsvReader`, `ReportColumns`,
  `ReportValues`, `LoginHash`, the `ImportBatch` aggregate), `application` (`ImportTrades`, `ImportBatchStore`,
  `TradesWithNotes`, `ImportBatchExport`, `ImportBatchErasure`, `ImportErrorCode`), `infrastructure`
  (`JdbcImportBatchStore`), `api` (`ImportController`: `importTradeReport`, `listMyImports`, `getMyImport`,
  `undoImport`). Additive in `journal.trade`: `Trade.imported` and `Trade.reimport`, `TradeStore.findByPositions`,
  `idsImportedBy`, `deleteImportedBy`. `JournalDataExporter` adds `"imports"`; `JournalAccountDeletion` erases the
  batches after the trades and before the accounts.
- **C.** `features/journal/imports/` (`api.ts`, `types.ts`, `schemas.ts`, `ImportDialog`, `ImportsPage`); an "Import
  report" action per active account on `/journal/accounts`; `/journal/imports`; menu entry "Imports"; six error messages.
- **Checks run.** `./mvnw clean verify -Dmodule=journal` (214 unit and boundary tests, 89 integration tests incl. 14 in
  `ImportsIT`; domain and application line coverage of the import code 99 %), `-Dmodule=app` (69 unit, 43 integration
  tests incl. `OpenApiDocumentIT`), `spotless:check`; `sh scripts/gen-api.sh`; frontend `format:check`, `lint`,
  `typecheck`, `test` (790 tests), `build` with `check-bundles.mjs`. All green. `-Dmodule=identity` was not run (no
  identity test reads the journal's export keys); the phase close runs everything.

Decisions taken in the build:

- An HTML file without a "Positions" table is `IMPORT_FORMAT_UNKNOWN`; more than 5 000 position rows is
  `IMPORT_FILE_TOO_LARGE`; an empty file is `400 VALIDATION_FAILED`; a missing column is `IMPORT_LAYOUT_UNKNOWN` whose
  `detail` names the column (the dialog shows it).
- The file is decoded by its byte-order mark (UTF-8, UTF-16LE, UTF-16BE), UTF-16LE without a mark when every second byte
  is zero (MT5 saves its reports so), otherwise strict UTF-8. Times `yyyy.MM.dd HH:mm[:ss]`, also with `-`; numbers may
  carry spaces as thousands separators; an `S / L` or `T / P` of 0 or empty is no level.
- The same position twice in one file: the later row is refused. A row's `line` is its line in the file (jsoup's tracked
  position for HTML).
- One `ImportResult` answers both calls (`batch` null on a dry run) and carries the account's `serverUtcOffsetMinutes`
  in use. The stored report keeps only line, position id, outcome and reason.
- A real import locks the account row (`FOR UPDATE`), so two imports into one account run one after the other and the
  second sees the first's trades as updates. Updates are written first; a trade changed meanwhile (version) refuses its
  row ("The trade changed while importing; import the report again.").
- An update keeps the trade's `import_batch_id` (the batch that created it), so undo never deletes a trade it only
  updated. `import_batches_account_fk` cascades with the account; a trade's link to a deleted batch is set to null.
- Imported instruments are never created: an unknown symbol refuses the row and names the Instruments page.
- The undo confirmation counts the created trades with notes through the `TradesWithNotes` port; no feature implements it
  yet (follow-up for JRN-05, JRN-06, JRN-08), so it shows 0 until then.
- Follow-up after the merge of JRN-05 and JRN-06: `undoImport` passes the created trades' ids to every
  `TradeDeletionHook` before it deletes them (JRN-06: the image bytes leave `storage_usage`, the files go after the
  commit), as `deleteTrade` does; `TradePlanNotes` (a plan) and `TradeImageNotes` (an image or a TradingView link)
  implement `TradesWithNotes`, so the confirmation counts them; JRN-08 adds the review's. Tested in `ImportTradesTest`
  and `ImportsIT` (`-Dmodule=journal`: 317 unit and boundary, 139 integration tests; `spotless:check`; all green).

What a real MT5 report must confirm (W16): the header names, `colspan`s and hidden cells of the "Positions" table; the
UTF-16LE encoding; the time format; the thousands separator and decimal mark of volume, price and profit; the layout of
the "Account:" cell (login as its leading digits); the totals row after the positions; and that no other section uses a
heading row of "Positions". The fixtures `mt5-report.html` and `positions.csv` under `src/test/resources/journal/import/`
are hand-made.
