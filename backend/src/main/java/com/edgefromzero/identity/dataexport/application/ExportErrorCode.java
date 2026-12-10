package com.edgefromzero.identity.dataexport.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the data export (IDN-12). */
public enum ExportErrorCode implements ErrorCode {
    EXPORT_TOO_SOON(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ExportErrorCode(HttpStatus status) {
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
