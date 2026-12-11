package com.edgefromzero.identity.sanction.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of ban and mute. */
public enum SanctionErrorCode implements ErrorCode {
    ALREADY_BANNED(HttpStatus.CONFLICT),
    ALREADY_MUTED(HttpStatus.CONFLICT),
    SANCTION_TARGET_PROTECTED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    SanctionErrorCode(HttpStatus status) {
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
