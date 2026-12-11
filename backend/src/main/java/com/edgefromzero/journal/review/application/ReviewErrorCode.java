package com.edgefromzero.journal.review.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * Error codes of the Review after the trade (JRN-08); an unknown Trade is {@code TradeErrorCode.TRADE_NOT_FOUND}, the
 * Mistakes' refusals are JRN-09's.
 */
public enum ReviewErrorCode implements ErrorCode {
    /** A Review saved for a Trade that is not {@code CLOSED} (decision 22). */
    TRADE_NOT_CLOSED(HttpStatus.CONFLICT),
    /** A lesson Post newly chosen that is not a Published Post (decision 22). */
    LESSON_POST_NOT_FOUND(HttpStatus.NOT_FOUND);

    private final HttpStatus status;

    ReviewErrorCode(HttpStatus status) {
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
