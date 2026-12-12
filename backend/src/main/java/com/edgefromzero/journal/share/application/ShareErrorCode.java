package com.edgefromzero.journal.share.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * Error codes of Shared trades (JRN-15). An unknown Trade is {@code TradeErrorCode.TRADE_NOT_FOUND}, an unknown image
 * {@code ImageErrorCode.IMAGE_NOT_FOUND}, a Trade that is not closed {@code ReviewErrorCode.TRADE_NOT_CLOSED}.
 */
public enum ShareErrorCode implements ErrorCode {
    /** The member has an active Mute, so they cannot post to the forum. */
    MEMBER_MUTED(HttpStatus.FORBIDDEN),
    /** The Trade already has a {@code SHARED} share ({@code shared_trades_trade_shared_uq}). */
    TRADE_ALREADY_SHARED(HttpStatus.CONFLICT),
    /** No Shared trade of the caller has this id. */
    SHARE_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** The Shared trade is already unshared. */
    SHARE_ALREADY_UNSHARED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ShareErrorCode(HttpStatus status) {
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
