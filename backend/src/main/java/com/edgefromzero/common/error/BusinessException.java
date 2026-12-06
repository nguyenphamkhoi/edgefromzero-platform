package com.edgefromzero.common.error;

import java.util.Objects;

/** A broken business rule. It is answered with the status and code of its {@link ErrorCode}, never as a 500. */
public class BusinessException extends RuntimeException {

    private final transient ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    }

    public ErrorCode errorCode() {
        return errorCode;
    }
}
