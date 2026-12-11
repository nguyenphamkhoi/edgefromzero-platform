package com.edgefromzero.identity.oauth.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the linked logins. */
public enum OAuthErrorCode implements ErrorCode {
    /** The account has no password, so its last way to log in would be gone. */
    PASSWORD_REQUIRED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    OAuthErrorCode(HttpStatus status) {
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
