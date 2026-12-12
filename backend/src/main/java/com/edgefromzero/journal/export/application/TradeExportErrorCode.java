package com.edgefromzero.journal.export.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the CSV export (JRN-14). */
public enum TradeExportErrorCode implements ErrorCode {
    /** More than {@link TradeCsvExport#MAX_ROWS} Trades match the filter, counted before anything is written. */
    EXPORT_TOO_LARGE(HttpStatus.BAD_REQUEST);

    private final HttpStatus status;

    TradeExportErrorCode(HttpStatus status) {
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
