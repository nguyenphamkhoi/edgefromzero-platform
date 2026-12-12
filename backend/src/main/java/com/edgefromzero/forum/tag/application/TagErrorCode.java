package com.edgefromzero.forum.tag.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of forum Tags (FRM-02). */
public enum TagErrorCode implements ErrorCode {
    /** An unknown Tag id on a staff action, or an unknown Tag Slug in the thread list filter. */
    TAG_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** Another Tag holds the Slug of the name (also a clash lost under concurrency, through {@code tags_slug_uq}). */
    TAG_SLUG_TAKEN(HttpStatus.CONFLICT);

    private final HttpStatus status;

    TagErrorCode(HttpStatus status) {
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
