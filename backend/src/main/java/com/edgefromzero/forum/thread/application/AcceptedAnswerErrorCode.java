package com.edgefromzero.forum.thread.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * Error codes of Accepted answers (FRM-07). {@code THREAD_NOT_FOUND}, {@code MEMBER_MUTED} and {@code REPLY_NOT_FOUND}
 * are the Thread's and the Reply's codes.
 */
public enum AcceptedAnswerErrorCode implements ErrorCode {
    /** The Thread's Category is not (or no longer) in Q&amp;A mode, so no answer can be marked or cleared. */
    NOT_A_QA_CATEGORY(HttpStatus.CONFLICT);

    private final HttpStatus status;

    AcceptedAnswerErrorCode(HttpStatus status) {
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
