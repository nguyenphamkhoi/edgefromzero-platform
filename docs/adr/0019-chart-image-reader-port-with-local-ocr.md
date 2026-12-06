# 0019. Chart image reader: a port, local OCR with the tesseract CLI by default; values only pre-fill the form

- Status: Accepted
- Date: 2026-12-06
- Feature: JRN-07

## Context

Journal screenshots (MT5 trade windows, TradingView charts with the position tool) often show the symbol, timeframe,
entry, stop-loss and take-profit. Reading them saves typing. A vision AI reads charts better but costs money per image; the
owner decides that later.

## Decision

1. `journal.application.ChartImageReader` port: `ChartReading read(StoredImage image)`, where `ChartReading` holds
   optional fields (symbol, timeframe, direction, entry, stop-loss, take-profit, time) each with a confidence and the text
   it came from.
2. Default adapter `TesseractChartImageReader`: runs `tesseract <file> stdout --psm 11` with `ProcessBuilder` (no Java
   library), a 20-second timeout and one process at a time (a semaphore, to protect the 2 vCPU), on a grayscale, 2×
   upscaled copy made with the JDK. A parser maps the text to fields with patterns for MT5 and TradingView labels and the
   account's instruments.
3. `NoChartImageReader` (returns an empty reading) when `CHART_READER=none` or `tesseract` is missing (local machines);
   tests use a fake. A vision adapter is added only after the owner approves its cost (WAITING_ON_USER).
4. **Pre-fill only:** the reading fills empty form fields, each marked "read from image" until the user edits or confirms
   it; the save request carries no reading and the server never fills a field from an image by itself.

## Consequences

- No running cost; OCR on a chart is imperfect, so the confirmation step is the safety.
- The app image gains `tesseract-ocr` and its English data (about 30 MB).
