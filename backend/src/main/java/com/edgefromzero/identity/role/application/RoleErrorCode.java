package com.edgefromzero.identity.role.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the role change. */
public enum RoleErrorCode implements ErrorCode {
    LAST_ADMINISTRATOR(HttpStatus.CONFLICT);

    private final HttpStatus status;

    RoleErrorCode(HttpStatus status) {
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
