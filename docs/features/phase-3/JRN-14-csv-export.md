# JRN-14 — CSV export

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend) |
| Status | Planned |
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

- [ ] Export the filtered trades with every field as CSV (plain values, no formulas, a cell starting with `=`, `+`, `-` or `@` prefixed with `'`)
- [ ] Every trade matching JRN-02's `TradeFilter` (any status), newest entry first, at most 20 000 rows (`400 EXPORT_TOO_LARGE`, counted before writing) (decision 31, derived)
- [ ] Columns (decision 31), one row per trade: id, account, account currency, instrument, direction, status, timeframe, setup, planned entry/SL/TP/size, entry time, entry price, size, initial SL/TP, final SL/TP, exits (`time@price×size` joined by `; `), close time, commission, swap, gross, net, initial risk, R, duration (seconds), source, position id, tags, rule flags, thesis, confluences, higher-timeframe context, rationale, invalidation, confidence, emotions before and intensity, checklist (`text=answer` joined by `; `), plan followed, mistakes (`name (cost R)` joined by `; `), emotions after and intensity, went well, lesson, lesson post id, image count (derived)
- [ ] RFC 4180 (comma, CRLF, quotes doubled, a field with comma, quote or line break quoted), UTF-8 with a BOM; times ISO-8601 with the member's offset (`MemberTimeZones`); numbers plain with `.` as the decimal point; the formula guard applies to every cell, numbers included (a negative number becomes `'-12.5`, as the criterion asks) (derived)
- [ ] Written as a stream from one query plus batched child reads (≤ 500 trades per batch), no N+1; tests: a thesis `=SUM(A1)` exports `'=SUM(A1)`, a comma and a line break are quoted, another member's trades are absent, an Administrator's token exports only its own (derived)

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
