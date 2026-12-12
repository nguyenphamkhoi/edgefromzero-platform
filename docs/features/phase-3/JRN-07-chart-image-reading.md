# JRN-07 — Chart image reading

| | |
|---|---|
| Phase | 3 — Trading journal |
| Module | journal (+ frontend, deploy) |
| Status | Done |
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

- [x] ADR 0019: "Read from image" on a screenshot fills only empty fields, each marked until confirmed; nothing is saved without the user's confirmation; with no reader available the button says so
- [x] Port `journal.image.application.ChartImageReader` (`ChartReading read(StoredImage)`); adapters `TesseractChartImageReader` (`tesseract <file> stdout --psm 11` through `ProcessBuilder`, 20-second timeout then the process is killed, a grayscale 2× upscaled copy made with the JDK in a temporary file deleted afterwards, one process at a time by a semaphore) and `NoChartImageReader`; `ChartTextParser` (pure domain) maps OCR text to fields with patterns for MT5 trade windows and TradingView position labels and the member's instrument symbols (derived)
- [x] Configuration (decision 20): `CHART_READER` (`platform.journal.chart-reader`) `tesseract` or `none`, default `none`; `tesseract` chosen but missing on the path → `NoChartImageReader` and one warning at start; `compose.prod.yml` sets `tesseract` (the image installs it); the variable is in `.env.example` and LOCAL_DEVELOPMENT (derived)
- [x] The reader is not free within 5 s → `429 CHART_READER_BUSY` with `Retry-After: 5`; `none` → `409 CHART_READER_UNAVAILABLE`; a TradingView link → `409 IMAGE_NOT_READABLE` (derived)
- [x] The reading is never stored and never written into a trade or plan by the server; the save requests of JRN-02 and JRN-05 carry no reading (ADR 0019 point 4); the OCR text is not logged (derived)
- [x] Tests: `ChartTextParserTest` on recorded OCR texts of an MT5 trade window and a TradingView long and short position (fixtures in test resources); the reader endpoint with a fake reader (success, busy, unavailable, another member's image → `404`, also for an Administrator's token); `TesseractChartImageReaderIT` runs only where `tesseract` is installed (`assumeTrue`) (derived)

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

Built in slices A (journal), D (deploy) and C (frontend); no migration.

- **A.** Package `journal.image`: `domain` (`ChartTextParser`, `ChartReading`, `ReadField`), `application`
  (`ChartImageReader` port, `StoredImage`, `ChartReadings` with `getChartReaderStatus` and `readTradeImage`,
  `ChartReadingContextStore`, `ChartReadingView`, `ChartReaderStatusView`, `ChartReaderBusyException`,
  `ChartReaderErrorCode` with `CHART_READER_UNAVAILABLE`, `IMAGE_NOT_READABLE`, `CHART_READER_BUSY`),
  `infrastructure` (`TesseractChartImageReader`, `NoChartImageReader`, `ChartReaderConfig`,
  `JdbcChartReadingContextStore`), `api` (`ChartReaderController`). `platform.journal.chart-reader:
  ${CHART_READER:none}` in `application.yml`. `common.error.RateLimitedException` gained a constructor with its own
  code, so `429 CHART_READER_BUSY` carries `Retry-After: 5` through the global handler.
- **D.** `CHART_READER: ${CHART_READER:-tesseract}` in `deploy/prod/compose.prod.yml`, `CHART_READER=` in
  `deploy/prod/.env.example`, `CHART_READER: tesseract` in the compose `app` profile (the image installs it), the
  variable row and a "The chart reader" section in `docs/LOCAL_DEVELOPMENT.md`.
- **C.** `features/journal/images/`: `useChartReaderStatus`, `useReadTradeImage`, `reading.ts` (what a reading fills:
  only empty fields), `readingTarget.ts` (a Zustand store: the open trade form a panel's reading goes to),
  `useReadMarks.ts`, components `ReadFromImageButton`, `ReadFromImages` (the list inside the open dialog), `ReadMark`
  ("Read from image — confirm" with the source text, the confidence and Confirm). `TradeImagesPanel` shows the button on
  each file while a form of its trade is open; `TradeForm` (prop `reading`) and `OpenTradeDialog` fill, mark and block
  Save/Open until every mark is confirmed or edited; `EditTradePage` shows the trade's screenshots under the form. Three
  error messages.
- **Checks run.** `./mvnw clean verify -Dmodule=journal` (341 unit and boundary tests, 149 integration tests: 14
  `ChartTextParserTest`, 6 `TesseractChartImageReaderTest`, 4 `ChartReaderConfigTest`, 10 `ChartReadingIT`;
  `TesseractChartImageReaderIT` skipped, `tesseract` is not installed on this machine); `-Dmodule=common` (for
  `RateLimitedException`); `spotless:check`; `sh scripts/gen-api.sh`; `sh deploy/prod/test/check-env-example.sh`;
  `docker compose -f deploy/compose.yml config`; frontend `format:check`, `lint`, `typecheck`, `test` (840 tests; one
  forum page test timed out under load and passed when run again), `build` with `check-bundles.mjs`. All green. Line
  coverage: `ChartTextParser` 99 %, `ChartReadings` 87 %, `TesseractChartImageReader` 85 %.

Decisions and deviations:

- `ChartReading` and `ReadField` live in `journal.image.domain`, since the pure parser produces them; the port keeps
  `ChartReading read(StoredImage)`, and `StoredImage` carries the member's Instrument symbols, the only symbols a reading
  answers (a broker suffix such as `m` or `.r` and an exchange prefix such as `OANDA:` are allowed).
- The parser reads the chart's time as shown (server time); the application turns it into an instant with the offset of
  the trade's account. Prices keep the decimals read. A stop-loss or take-profit on the wrong side of the entry is
  dropped. TradingView's position tool labels give only distances: the entry, stop-loss and take-profit are the three
  prices of the scale that lie those distances apart (long when the target is above).
- Order of the checks: owner (`404 IMAGE_NOT_FOUND`, also for an Administrator and a file missing in storage), then
  the reader (`409 CHART_READER_UNAVAILABLE`), then a link (`409 IMAGE_NOT_READABLE`). `readTradeImage` is not
  transactional: its reads are single statements and the OCR runs with no transaction or lock held.
- `TesseractChartImageReader`: the executable found on the `PATH` at start, `OMP_THREAD_LIMIT=1` for the process (one
  OCR thread on the 2 vCPU), the grayscale copy scaled 2× but kept within 25 megapixels, output cut at 1 MB; an
  undecodable image, a failing engine or a timeout answers an empty reading with a warning that holds no OCR text. An
  unknown `CHART_READER` value stops the start.
- The OCR fixtures (`backend/src/test/resources/journal/chart-reading/`) are written by hand in the shape `tesseract
  --psm 11` gives, since `tesseract` is not on this machine (W3); `TesseractChartImageReaderIT` renders a screenshot and
  checks the real engine where it is installed.
- Frontend: the new-trade form has no screenshots yet (images belong to a saved trade, JRN-06), so a reading fills the
  edit form (with the trade's screenshots shown under it) and the open dialog (a list of the trade's files inside it);
  `PlanForm` holds none of the read fields (planned levels are on the trade, decision 7) and is not changed. The
  direction counts as empty only on an untouched new trade, so a saved direction is never replaced. A field filled from
  a reading is confirmed by its Confirm button or by editing it.

