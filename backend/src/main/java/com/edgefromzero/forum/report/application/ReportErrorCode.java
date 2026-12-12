package com.edgefromzero.forum.report.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Reports and the Moderation queue (FRM-12). A missing target is the common {@code NOT_FOUND}. */
public enum ReportErrorCode implements ErrorCode {
    /** The member already has an open Report on this target. */
    REPORT_ALREADY_OPEN(HttpStatus.CONFLICT),
    /** A member reports their own content or themself. */
    REPORT_OWN_TARGET(HttpStatus.CONFLICT),
    /** The target's Reports were closed by another decision. */
    REPORTS_ALREADY_DECIDED(HttpStatus.CONFLICT),
    /** The decision does not fit the target (a Member hidden or deleted, an author-based decision without an author). */
    DECISION_NOT_ALLOWED(HttpStatus.CONFLICT),
    /** {@code MUTE_AUTHOR} while the author has no active Mute. */
    AUTHOR_NOT_MUTED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ReportErrorCode(HttpStatus status) {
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
