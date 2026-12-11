package com.edgefromzero.forum.thread.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of forum Threads (FRM-03); {@code MEMBER_MUTED} answers every forum write of a muted Member. */
public enum ThreadErrorCode implements ErrorCode {
    /** An unknown, hidden or deleted Thread, and another member's Thread on an edit. */
    THREAD_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** The Member has an active Mute (Phase 2 decisions 11, 12). */
    MEMBER_MUTED(HttpStatus.FORBIDDEN),
    /** The Category accepts new Threads from {@code FORUM_MODERATE} holders only. */
    CATEGORY_STAFF_ONLY(HttpStatus.FORBIDDEN),
    /** The author's 24-hour edit window is over (decision 36). */
    EDIT_WINDOW_CLOSED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ThreadErrorCode(HttpStatus status) {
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
