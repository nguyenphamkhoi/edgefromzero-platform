package com.edgefromzero.common.storage;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** The errors of uploads and file storage (OPS-06). */
public enum StorageErrorCode implements ErrorCode {
    IMAGE_INVALID(HttpStatus.BAD_REQUEST),
    IMAGE_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE),
    QUOTA_EXCEEDED(HttpStatus.CONFLICT),
    STORAGE_KEY_INVALID(HttpStatus.BAD_REQUEST);

    private final HttpStatus status;

    StorageErrorCode(HttpStatus status) {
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
