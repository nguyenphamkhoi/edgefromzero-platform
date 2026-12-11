package com.edgefromzero.forum.reply.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * Error codes of forum Replies (FRM-04). {@code MEMBER_MUTED}, {@code THREAD_NOT_FOUND} and {@code EDIT_WINDOW_CLOSED}
 * are the Thread's codes.
 */
public enum ReplyErrorCode implements ErrorCode {
    /**
     * An unknown, deleted or hidden Reply, a Reply of another Thread as the answered one, and another member's Reply on an
     * edit or deletion.
     */
    REPLY_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** The Thread is locked (FRM-08) and the caller holds no {@code FORUM_MODERATE}. */
    THREAD_LOCKED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ReplyErrorCode(HttpStatus status) {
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
