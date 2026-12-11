# JRN-07 — Chart image reading

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend, deploy) |
| Status | Planned |
| Depends on | JRN-06, JRN-05 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 3, JRN-07 |

Slices: A journal · D deploy · C frontend. Migration prefix `V2026121308` (no migration expected).

## 1. Goal

From a screenshot of a trade, the member asks the app to read the symbol, timeframe, direction, prices and time; the
values only pre-fill empty form fields and are saved only after the member confirms them
([ADR 0019](../../adr/0019-chart-image-reader-port-with-local-ocr.md)).

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| GET | `/api/v1/journal/chart-reader` | `JOURNAL_USE` | — | `200 {available}` | — |
| POST | `/api/v1/journal/images/{id}/reading` | `JOURNAL_USE` | — | `200 {fields:{symbol?, timeframe?, direction?, entry?, stopLoss?, takeProfit?, time?}}`, each `{value, confidence, sourceText}` | `404 IMAGE_NOT_FOUND`, `409 CHART_READER_UNAVAILABLE`, `409 IMAGE_NOT_READABLE` (a link), `429 CHART_READER_BUSY` (`Retry-After: 5`) |

Prices travel as decimal strings; `time` as an instant read with the trade account's server offset; `confidence`
0.0–1.0. Method names: `getChartReaderStatus`, `readTradeImage`.

## 3. Rules and acceptance criteria

- [ ] ADR 0019: "Read from image" on a screenshot fills only empty fields, each marked until confirmed; nothing is saved without the user's confirmation; with no reader available the button says so
- [ ] Port `journal.image.application.ChartImageReader` (`ChartReading read(StoredImage)`); adapters `TesseractChartImageReader` (`tesseract <file> stdout --psm 11` through `ProcessBuilder`, 20-second timeout then the process is killed, a grayscale 2× upscaled copy made with the JDK in a temporary file deleted afterwards, one process at a time by a semaphore) and `NoChartImageReader`; `ChartTextParser` (pure domain) maps OCR text to fields with patterns for MT5 trade windows and TradingView position labels and the member's instrument symbols (derived)
- [ ] Configuration (decision 20): `CHART_READER` (`platform.journal.chart-reader`) `tesseract` or `none`, default `none`; `tesseract` chosen but missing on the path → `NoChartImageReader` and one warning at start; `compose.prod.yml` sets `tesseract` (the image installs it); the variable is in `.env.example` and LOCAL_DEVELOPMENT (derived)
- [ ] The reader is not free within 5 s → `429 CHART_READER_BUSY` with `Retry-After: 5`; `none` → `409 CHART_READER_UNAVAILABLE`; a TradingView link → `409 IMAGE_NOT_READABLE` (derived)
- [ ] The reading is never stored and never written into a trade or plan by the server; the save requests of JRN-02 and JRN-05 carry no reading (ADR 0019 point 4); the OCR text is not logged (derived)
- [ ] Tests: `ChartTextParserTest` on recorded OCR texts of an MT5 trade window and a TradingView long and short position (fixtures in test resources); the reader endpoint with a fake reader (success, busy, unavailable, another member's image → `404`, also for an Administrator's token); `TesseractChartImageReaderIT` runs only where `tesseract` is installed (`assumeTrue`) (derived)

## 4. Data and events

No table. Package `journal.image` (`application.ChartImageReader`, `ChartReading`, `domain.ChartTextParser`,
`infrastructure.TesseractChartImageReader`, `NoChartImageReader`, `ChartReaderConfig`). Deploy: `CHART_READER=tesseract`
in `deploy/prod/compose.prod.yml` and `deploy/prod/.env.example` (`check-env-example.sh` runs), LOCAL_DEVELOPMENT
(how to try it with `tesseract` installed). No event.

## 5. Security

`JOURNAL_USE`; the image is opened only after the owner check; the process gets a temporary file path built by the
application (no client input on the command line); timeout and semaphore protect the 2 vCPU. Not audited.

## 6. Frontend

Journal chunk: a "Read from image" button on each file image of `TradeImagesPanel` while a trade form or `PlanForm` is
open (disabled with "Chart reader not available on this server" when `available` is false); the reading fills only
empty fields of the new-trade form, the edit form and the open dialog (symbol → instrument picker, direction, entry,
SL, TP, time; timeframe → the trade's timeframe), each filled field shows a "Read from image — confirm" mark with a
Confirm button; editing the field also confirms it; Save stays disabled while a mark is unconfirmed. Tests: a filled
field is never one that had a value, Save is blocked until every mark is confirmed, the unavailable state.

## 7. Result
