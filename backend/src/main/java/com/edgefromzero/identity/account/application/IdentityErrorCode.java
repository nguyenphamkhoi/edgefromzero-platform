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
    TOTP_ALREADY_ENABLED(HttpStatus.CONFLICT),
    TOTP_NOT_PENDING(HttpStatus.CONFLICT),
    TOTP_NOT_ENABLED(HttpStatus.CONFLICT),
    TOTP_REQUIRED_FOR_STAFF(HttpStatus.CONFLICT),
    MFA_CODE_INVALID(HttpStatus.BAD_REQUEST),
    MFA_TICKET_INVALID(HttpStatus.UNAUTHORIZED),
    /** The same {@code MFA_CODE_INVALID} code on the login step, where the answer is 401 instead of 400. */
    LOGIN_MFA_CODE_INVALID(HttpStatus.UNAUTHORIZED, "MFA_CODE_INVALID"),
    CURRENT_PASSWORD_INVALID(HttpStatus.BAD_REQUEST),
    PASSWORD_NOT_SET(HttpStatus.CONFLICT),
    EMAIL_UNCHANGED(HttpStatus.BAD_REQUEST),
    EMAIL_TAKEN(HttpStatus.CONFLICT),
    RECENT_LOGIN_REQUIRED(HttpStatus.FORBIDDEN),
    /** ADM-05: the setting {@code registration.open} is off; no new account by registration or OAuth login. */
    REGISTRATION_CLOSED(HttpStatus.FORBIDDEN);

    private final HttpStatus status;
    private final String code;

    IdentityErrorCode(HttpStatus status) {
        this(status, null);
    }

    IdentityErrorCode(HttpStatus status, String code) {
        this.status = status;
        this.code = code;
    }

    @Override
    public String code() {
        return code == null ? name() : code;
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
