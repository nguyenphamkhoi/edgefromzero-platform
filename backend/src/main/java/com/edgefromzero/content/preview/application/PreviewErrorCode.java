package com.edgefromzero.content.preview.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Preview links (CMS-15). */
public enum PreviewErrorCode implements ErrorCode {
    /** The token is unknown, expired or replaced by a newer link of the Post: one answer for all three. */
    PREVIEW_NOT_FOUND(HttpStatus.NOT_FOUND);

    private final HttpStatus status;

    PreviewErrorCode(HttpStatus status) {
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
