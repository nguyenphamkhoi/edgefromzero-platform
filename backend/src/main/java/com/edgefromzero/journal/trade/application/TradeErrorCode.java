package com.edgefromzero.journal.trade.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Trades (JRN-02). */
public enum TradeErrorCode implements ErrorCode {
    /** No Trade of the caller has this id; another member's Trade answers the same, also to an Administrator. */
    TRADE_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** The Exits do not fit: more than the size, one before the entry, or a size of 0 or less (decision 9). */
    TRADE_EXITS_INVALID(HttpStatus.CONFLICT),
    /** The status does not allow the step: open or cancel what is not planned, a closed Trade back to open. */
    TRADE_TRANSITION_INVALID(HttpStatus.CONFLICT),
    /** A new Trade (or a Trade moved to another account) on an archived Trading account. */
    ACCOUNT_ARCHIVED(HttpStatus.CONFLICT),
    /** A retired Setup chosen on a new Trade, or newly chosen on a Trade (hand-over from JRN-04). */
    SETUP_RETIRED(HttpStatus.CONFLICT),
    /** "Require plan" is on and the Trade opens (or is created as open) without a complete Plan (JRN-05). */
    TRADE_PLAN_REQUIRED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    TradeErrorCode(HttpStatus status) {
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
