package com.edgefromzero.journal.image.application;

/** The chart reader was not free within its wait (5 seconds): answered {@code 429 CHART_READER_BUSY}. */
public class ChartReaderBusyException extends RuntimeException {

    public ChartReaderBusyException() {
        super("The chart reader is busy.");
    }
}
