package com.edgefromzero.forum.category.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of forum Categories (FRM-01); FRM-03 adds the ones about Threads in a Category. */
public enum CategoryErrorCode implements ErrorCode {
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** Another Category holds the Slug (also a clash lost under concurrency, through {@code categories_slug_uq}). */
    CATEGORY_SLUG_TAKEN(HttpStatus.CONFLICT),
    /** A System category is never deleted and keeps its Slug, who may start Threads and its Q&A mode. */
    CATEGORY_SYSTEM_PROTECTED(HttpStatus.CONFLICT),
    /** A Category that holds Threads (of any status) is not deleted (FRM-03). */
    CATEGORY_NOT_EMPTY(HttpStatus.CONFLICT);

    private final HttpStatus status;

    CategoryErrorCode(HttpStatus status) {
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
