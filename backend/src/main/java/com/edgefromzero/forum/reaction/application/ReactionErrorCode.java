package com.edgefromzero.forum.reaction.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * Error codes of forum Reactions (FRM-06). {@code MEMBER_MUTED}, {@code THREAD_NOT_FOUND} and {@code REPLY_NOT_FOUND} are
 * the Thread's and the Reply's codes.
 */
public enum ReactionErrorCode implements ErrorCode {
    /** The caller wrote the post they react to. */
    OWN_POST_REACTION(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ReactionErrorCode(HttpStatus status) {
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
