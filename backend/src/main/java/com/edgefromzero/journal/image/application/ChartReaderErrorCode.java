package com.edgefromzero.journal.image.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the chart reader (JRN-07); another member's image is {@code 404 IMAGE_NOT_FOUND}. */
public enum ChartReaderErrorCode implements ErrorCode {
    /** This server reads no images ({@code CHART_READER=none}, or {@code tesseract} missing). */
    CHART_READER_UNAVAILABLE(HttpStatus.CONFLICT),
    /** The image is a TradingView link, which is never fetched. */
    IMAGE_NOT_READABLE(HttpStatus.CONFLICT),
    /** The reader is reading another image and was not free within 5 seconds; {@code Retry-After: 5}. */
    CHART_READER_BUSY(HttpStatus.TOO_MANY_REQUESTS);

    private final HttpStatus status;

    ChartReaderErrorCode(HttpStatus status) {
        this.status = status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public HttpStatus status() {
        return status;
    }
}
