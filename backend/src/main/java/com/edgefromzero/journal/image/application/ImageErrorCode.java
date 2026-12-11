package com.edgefromzero.journal.image.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * Error codes of Trade images (JRN-06). An invalid or too large upload and a full quota are the storage codes
 * ({@code IMAGE_INVALID}, {@code IMAGE_TOO_LARGE}, {@code QUOTA_EXCEEDED}); another member's Trade is
 * {@code TRADE_NOT_FOUND}.
 */
public enum ImageErrorCode implements ErrorCode {
    /** No image of the caller has this id (another member's included, also for an Administrator), or a link's content. */
    IMAGE_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** The link is not a TradingView snapshot link ({@code https://www.tradingview.com/x/<id>/}). */
    TRADINGVIEW_LINK_INVALID(HttpStatus.BAD_REQUEST),
    /** The Trade already holds 20 images (files and links together). */
    TRADE_IMAGE_LIMIT(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ImageErrorCode(HttpStatus status) {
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
