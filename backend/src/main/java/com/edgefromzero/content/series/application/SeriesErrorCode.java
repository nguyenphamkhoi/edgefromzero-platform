package com.edgefromzero.content.series.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Series and Lessons (CMS-04). */
public enum SeriesErrorCode implements ErrorCode {
    /** Another Series holds the Slug ({@code series_slug_uq}). */
    SERIES_SLUG_TAKEN(HttpStatus.CONFLICT),
    /** A Series with Lessons cannot be deleted; remove its Lessons first. */
    SERIES_NOT_EMPTY(HttpStatus.CONFLICT),
    /** The Post became a Lesson of another Series meanwhile (a lost race on {@code series_lessons_post_uq}). */
    POST_IN_OTHER_SERIES(HttpStatus.CONFLICT);

    private final HttpStatus status;

    SeriesErrorCode(HttpStatus status) {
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
