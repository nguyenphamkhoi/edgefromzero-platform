# JRN-14 — CSV export

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Done |
| Depends on | JRN-05, JRN-08 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-14 |

Slices: A journal · C frontend. Migration prefix `V2026121313` (no migration).

## 1. Goal

The member downloads the trades of the current filter as a CSV file with every field, safe to open in a spreadsheet.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/trades/export?<TradeFilter>` | `JOURNAL_USE` | — | `200 text/csv; charset=UTF-8`, `Content-Disposition: attachment; filename="journal-trades-<yyyy-MM-dd>.csv"`, `Cache-Control: no-store` | `400 VALIDATION_FAILED`, `400 EXPORT_TOO_LARGE` |

Method name: `exportMyTrades`.

## 3. Rules and acceptance criteria

- [x] Export the filtered trades with every field as CSV (plain values, no formulas, a cell starting with `=`, `+`, `-` or `@` prefixed with `'`)
- [x] Every trade matching JRN-02's `TradeFilter` (any status), newest entry first, at most 20 000 rows (`400 EXPORT_TOO_LARGE`, counted before writing) (decision 31, derived)
- [x] Columns (decision 31), one row per trade: id, account, account currency, instrument, direction, status, timeframe, setup, planned entry/SL/TP/size, entry time, entry price, size, initial SL/TP, final SL/TP, exits (`time@price×size` joined by `; `), close time, commission, swap, gross, net, initial risk, R, duration (seconds), source, position id, tags, rule flags, thesis, confluences, higher-timeframe context, rationale, invalidation, confidence, emotions before and intensity, checklist (`text=answer` joined by `; `), plan followed, mistakes (`name (cost R)` joined by `; `), emotions after and intensity, went well, lesson, lesson post id, image count (derived)
- [x] RFC 4180 (comma, CRLF, quotes doubled, a field with comma, quote or line break quoted), UTF-8 with a BOM; times ISO-8601 with the member's offset (`MemberTimeZones`); numbers plain with `.` as the decimal point; the formula guard applies to every cell, numbers included (a negative number becomes `'-12.5`, as the criterion asks) (derived)
- [x] Written as a stream from one query plus batched child reads (≤ 500 trades per batch), no N+1; tests: a thesis `=SUM(A1)` exports `'=SUM(A1)`, a comma and a line break are quoted, another member's trades are absent, an Administrator's token exports only its own (derived)

## 4. Data and events

No table. Package `journal.export` (`CsvWriter` with the guard, `TradeCsvExport`). No event.

## 5. Security

`JOURNAL_USE`; `user_id = :sub`. The file is produced for the owner's own request only (B7); nothing is stored. The
formula guard prevents CSV injection. Not audited.

## 6. Frontend

Journal chunk: "Export CSV" on `/journal/trades` with the current filter; downloads through the API client as a blob
(bearer token) and saves it with the server's file name; shows `EXPORT_TOO_LARGE` with a hint to narrow the filter.
Tests: the button calls the endpoint with the filter, the error message.

## 7. Result

Built in slices A (journal) and C (frontend). No migration, no table, no event, no new library.

- **A.** Package `journal.export`: `domain.CsvWriter` (RFC 4180 with CRLF, quotes doubled, a field with a comma, quote
  or line break quoted, the BOM; the formula guard puts `'` before a cell starting with `=`, `+`, `-`, `@`, a tab or a
  carriage return, numbers included), `application` (`TradeCsvExport.exportMyTrades` with `JOURNAL_USE`, `MAX_ROWS`
  20 000 counted first, `TradeCsvColumns` with the 49 columns and their cell texts, `TradeCsvRow`, the port
  `TradeCsvStore`, `CsvTarget`, `TradeExportErrorCode.EXPORT_TOO_LARGE`), `infrastructure.JdbcTradeCsvStore` (one query
  over the Trades joined to account, Instrument, Setup, Plan and Review with JRN-02's `TradeFilterSql`, read with a fetch
  size of 500, then per batch of 500 one query each for Exits, Tags, checklist answers, Mistakes and image counts;
  every query names the owner), `api.TradeExportController` (`GET /api/v1/journal/trades/export`, the parameters of
  `listMyTrades` including `toReview`). `TradeFilter` and the trade list are unchanged.
- **C.** `useExportTrades` in `features/journal/trades/api.ts` (an `arraybuffer` through the API client, a problem
  answer decoded so `ApiError` carries the code; the file name from `Content-Disposition`), `ExportTradesButton` on the
  `/journal/trades` toolbar with the list's current filter (including "to review"), the `EXPORT_TOO_LARGE` message with
  the hint to narrow the filter.
- **Checks run.** `./mvnw clean verify -Dmodule=journal` (403 unit and boundary tests with `CsvWriterTest` 7 and
  `TradeCsvExportTest` 6, 191 integration tests with `TradeExportIT` 7; JaCoCo check passed), `spotless:check`;
  `sh scripts/gen-api.sh` (runs `OpenApiDocumentIT`); frontend `format:check`, `lint`, `typecheck`, `test` (157 files,
  861 tests, with `ExportTradesButton.test.tsx` 2), `build` with `check-bundles.mjs`. All green.

Decisions taken in the build:

- One read-only transaction at `REPEATABLE READ`, so the count, the Trades and their children are one snapshot; the
  file's headers are set only once the count is allowed, so `EXPORT_TOO_LARGE` is an ordinary problem answer.
- Column names are snake_case English (`entry_time`, `r_multiple`, `duration_seconds`, …); enum values are written as
  stored (`LONG`, `CLOSED`, `MANUAL`, `PARTLY`, rule flag names); numbers without trailing zeros (`Decimals.format`).
- `entry_time` is `opened_at` (empty for a planned or cancelled Trade), although the order uses the entry time of
  decision 11 (`created_at` for those); `duration_seconds` is `closed_at − opened_at`, empty unless both are set.
- Lists inside a cell: Tags alphabetical, Exits by time (`time@price×size`), checklist answers by position, Mistakes in
  the Review's order (group, then name); a Mistake without a cost is written without ` (… R)`.
- `image_count` counts every row of `trade_images` of the Trade: screenshots and TradingView links.
- The file name's date is today in the Member's time zone (`MemberTimeZones`, UTC without a profile value).
- The formula guard also covers a leading tab and carriage return (OWASP's list), beyond the four characters of the
  criterion.
