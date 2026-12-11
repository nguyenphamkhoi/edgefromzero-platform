# JRN-03 — MT5 report import

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Planned |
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

- [ ] ADR 0024: HTML report and CSV; dry run shows the rows first; duplicates by position id update only execution fields; server time converted with the account's offset; a report of another account's login number is refused unless confirmed; import batches listed and undoable (deletes the trades the batch created)
- [ ] The format is read from the content (an HTML document with a "Positions" heading row, or a delimited text whose first line is a header), not from the file name; at most 5 MB (`400 IMPORT_FILE_TOO_LARGE`) and 5 000 data rows; jsoup for HTML, the module's own RFC 4180 reader for CSV (quoted fields, doubled quotes, `,` `;` or tab detected from the header line) (decision 13, derived)
- [ ] Columns by header name, never position: HTML "Positions" table `Time`, `Position`, `Symbol`, `Type`, `Volume`, `Price`, `S / L`, `T / P`, `Time`, `Price`, `Commission`, `Swap`, `Profit` (the first `Time`/`Price` open, the second close); CSV the same names or the aliases `Open Time`, `Close Time`, `Open Price`, `Close Price`, `Position ID`, `Stop Loss`, `Take Profit`; a missing one → `400 IMPORT_LAYOUT_UNKNOWN` naming it; MT5's space thousands separator and `yyyy.MM.dd HH:mm[:ss]` times are read (decision 13, derived)
- [ ] Only closed positions; `Type` `buy` → `LONG`, `sell` → `SHORT`, anything else refused with the reason; the symbol is matched to the member's instrument case-insensitively, an unknown one refuses the row ("unknown instrument"); a row with a bad number or time is refused with its line (derived)
- [ ] A created trade: `source IMPORT`, `CLOSED`, the open time and price, volume as size, one exit at the close time and price with the report's `Profit` as its result, commission, swap, `final_sl`/`final_tp` from `S / L`, `T / P` (0 or empty = none), initial SL/TP empty (so R is null until the owner enters the initial SL), `external_position_id` = `Position`, `import_batch_id` (decision 13, derived)
- [ ] An existing trade of the same account and position id is updated in its execution fields only (open and close times and prices, size, the exit, commission, swap, final SL/TP, results); plan, review, setup, tags, images, mistakes and the initial SL/TP are never touched; uniqueness under concurrency by `trades_account_position_uq` (derived)
- [ ] Times: report time − the account's `server_utc_offset_minutes` = UTC (a report at 10:00 with offset +120 is 08:00Z); the dialog shows the offset in use (derived)
- [ ] Login (decision 14): the report's "Account:" login is hashed (SHA-256 hex); no stored hash → stored on the first real import; a different hash → `409 IMPORT_ACCOUNT_MISMATCH` unless `confirmAccount=true`, which imports and keeps the stored hash; the login number is never stored, logged or returned (`loginMatches` true/false/null only) (derived)
- [ ] The dry run writes nothing (no batch, no trade, no hash); the import writes the batch, its rows (`report JSONB`: line, position id, outcome, reason) and the trades in one transaction; a refused row does not stop the others (derived)
- [ ] Undo (decision 15): deletes exactly the trades the batch created, with their child rows, and their image files after the commit; updated trades stay as they are; `undone_at` set; a second undo `409 IMPORT_ALREADY_UNDONE`; the batch stays listed as undone (derived)
- [ ] Another member's account or batch → `404`, also for an Administrator's token; batches are in the data export and the account deletion; tests with an MT5 HTML fixture, a CSV fixture, a duplicate, a mismatched login, an unknown symbol and a missing header (derived)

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
