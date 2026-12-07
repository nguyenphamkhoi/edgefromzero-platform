package com.edgefromzero.identity.account.application;

import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.identity.account.domain.RegistrationProblem;
import org.springframework.http.HttpStatus;

/** Error codes of the identity module. */
public enum IdentityErrorCode implements ErrorCode {
    HANDLE_INVALID(HttpStatus.BAD_REQUEST),
    HANDLE_RESERVED(HttpStatus.BAD_REQUEST),
    PASSWORD_TOO_WEAK(HttpStatus.BAD_REQUEST),
    HANDLE_TAKEN(HttpStatus.CONFLICT),
    TOKEN_INVALID(HttpStatus.BAD_REQUEST),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    REFRESH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED),
    TOKEN_REUSED(HttpStatus.UNAUTHORIZED),
    CURRENT_PASSWORD_INVALID(HttpStatus.BAD_REQUEST),
    PASSWORD_NOT_SET(HttpStatus.CONFLICT),
    EMAIL_UNCHANGED(HttpStatus.BAD_REQUEST),
    EMAIL_TAKEN(HttpStatus.CONFLICT);

    private final HttpStatus status;

    IdentityErrorCode(HttpStatus status) {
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

    /** The API error of a refused registration value. */
    public static ErrorCode of(RegistrationProblem problem) {
        return switch (problem) {
            case HANDLE_INVALID -> HANDLE_INVALID;
            case HANDLE_RESERVED -> HANDLE_RESERVED;
            case PASSWORD_TOO_WEAK -> PASSWORD_TOO_WEAK;
            case EMAIL_INVALID, DISPLAY_NAME_INVALID, PASSWORD_TOO_LONG -> CommonErrorCode.VALIDATION_FAILED;
        };
    }
}
