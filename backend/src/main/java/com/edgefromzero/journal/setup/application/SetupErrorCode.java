package com.edgefromzero.journal.setup.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Setups (JRN-04); JRN-02 adds {@code SETUP_RETIRED} for a Trade that picks a retired Setup. */
public enum SetupErrorCode implements ErrorCode {
    /** No Setup of the caller has this id (another Member's Setup included). */
    SETUP_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** Another Setup of the caller holds the name (also a clash lost under concurrency, {@code setups_user_name_uq}). */
    SETUP_NAME_TAKEN(HttpStatus.CONFLICT),
    /** A Trade uses the Setup ({@code trades_setup_fk}); retire it instead (Phase 3 plan, decision 34). */
    SETUP_IN_USE(HttpStatus.CONFLICT);

    private final HttpStatus status;

    SetupErrorCode(HttpStatus status) {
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
