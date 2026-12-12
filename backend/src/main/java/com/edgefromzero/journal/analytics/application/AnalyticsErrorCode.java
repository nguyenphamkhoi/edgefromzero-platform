package com.edgefromzero.journal.analytics.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Analytics (JRN-10). */
public enum AnalyticsErrorCode implements ErrorCode {
    /** The filter matches more Closed trades than one computation reads ({@link TradeAnalytics#MAX_TRADES}). */
    ANALYTICS_TOO_MANY_TRADES(HttpStatus.BAD_REQUEST);

    private final HttpStatus status;

    AnalyticsErrorCode(HttpStatus status) {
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
