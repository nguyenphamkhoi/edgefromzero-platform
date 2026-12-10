package com.edgefromzero.identity.useradmin.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of user management. */
public enum UserAdminErrorCode implements ErrorCode {
    ALREADY_VERIFIED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    UserAdminErrorCode(HttpStatus status) {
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
