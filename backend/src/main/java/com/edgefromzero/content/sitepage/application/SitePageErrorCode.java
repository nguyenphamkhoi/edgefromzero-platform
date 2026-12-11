package com.edgefromzero.content.sitepage.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Site pages (CMS-18). */
public enum SitePageErrorCode implements ErrorCode {
    /** The page changed since the editor read it: the sent {@code version} is not the stored one. */
    PAGE_VERSION_CONFLICT(HttpStatus.CONFLICT);

    private final HttpStatus status;

    SitePageErrorCode(HttpStatus status) {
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
