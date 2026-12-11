package com.edgefromzero.identity.profile.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the profile (IDN-11). */
public enum ProfileErrorCode implements ErrorCode {
    HANDLE_CHANGE_TOO_SOON(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ProfileErrorCode(HttpStatus status) {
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
