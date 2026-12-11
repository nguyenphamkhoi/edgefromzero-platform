package com.edgefromzero.journal.account.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Trading accounts (JRN-01). */
public enum AccountErrorCode implements ErrorCode {
    /** No Trading account of the caller has this id; another member's account answers the same. */
    TRADING_ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** Another Trading account of the caller has this name (case ignored), also under concurrency. */
    ACCOUNT_NAME_TAKEN(HttpStatus.CONFLICT),
    /** A Trade uses the account ({@code trades_account_fk}); archive it instead (Phase 3 plan, decision 34). */
    ACCOUNT_IN_USE(HttpStatus.CONFLICT);

    private final HttpStatus status;

    AccountErrorCode(HttpStatus status) {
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
