package com.edgefromzero.admin.eventhealth.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the Dead letter actions (ADM-06). */
public enum DeadLetterErrorCode implements ErrorCode {
    /** A re-drive of a row that is not {@code DEAD}, or a discard of one in {@code REDRIVE}. */
    DEAD_LETTER_STATE_INVALID(HttpStatus.CONFLICT),
    /** A sensitive event's Dead letter keeps no envelope, so there is nothing to deliver again. */
    DEAD_LETTER_NOT_REDRIVABLE(HttpStatus.CONFLICT);

    private final HttpStatus status;

    DeadLetterErrorCode(HttpStatus status) {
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
