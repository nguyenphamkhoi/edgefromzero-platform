package com.edgefromzero.journal.image.application;

import com.edgefromzero.journal.image.domain.ChartReading;

/**
 * The port that reads the symbol, timeframe, direction, prices and time from a chart screenshot (JRN-07, ADR 0019).
 * Adapters: {@code TesseractChartImageReader} (local OCR, one process at a time) and {@code NoChartImageReader} (off),
 * chosen by {@code platform.journal.chart-reader}; a vision adapter waits for the owner's approval of its cost (A5). A
 * reading only pre-fills a form and is never stored.
 */
public interface ChartImageReader {

    /** Whether this server reads images at all; false answers {@code 409 CHART_READER_UNAVAILABLE}. */
    boolean available();

    /**
     * Reads {@code image}; an image the engine cannot read answers {@link ChartReading#EMPTY}.
     *
     * @throws ChartReaderBusyException when the reader is not free within 5 seconds
     */
    ChartReading read(StoredImage image);
}
