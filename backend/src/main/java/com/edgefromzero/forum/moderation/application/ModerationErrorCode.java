package com.edgefromzero.forum.moderation.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * Error codes of forum moderation (FRM-08). {@code THREAD_NOT_FOUND}, {@code REPLY_NOT_FOUND} and
 * {@code CATEGORY_NOT_FOUND} are the Thread's, Reply's and Category's codes.
 */
public enum ModerationErrorCode implements ErrorCode {
    /** Only a {@code VISIBLE} Thread or Reply can be hidden. */
    ALREADY_HIDDEN(HttpStatus.CONFLICT),
    /** Only a {@code HIDDEN} Thread or Reply can be restored. */
    NOT_HIDDEN(HttpStatus.CONFLICT),
    /** A move to the Category the Thread is already in. */
    SAME_CATEGORY(HttpStatus.CONFLICT),
    /** A move into a System category, or of a Discussion thread out of its System category. */
    SYSTEM_CATEGORY_PROTECTED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ModerationErrorCode(HttpStatus status) {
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
