package com.edgefromzero.content.post.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Posts (CMS-01), the Publishing workflow (CMS-02) and Post images (CMS-07). */
public enum PostErrorCode implements ErrorCode {
    /** Another Post holds the Slug (a clash lost under concurrency, through {@code posts_slug_uq}). */
    SLUG_TAKEN(HttpStatus.CONFLICT),
    /** The Post changed since the editor read it: the sent {@code version} is not the stored one. */
    POST_VERSION_CONFLICT(HttpStatus.CONFLICT),
    /** The workflow action is not allowed from the Post's status (CMS-02 section 2). */
    POST_TRANSITION_INVALID(HttpStatus.CONFLICT),
    /** An In review or Scheduled Post cannot be edited (CMS-02). */
    POST_NOT_EDITABLE(HttpStatus.CONFLICT),
    /** An image of the body has no alt text: no submit, approve or edit while Published (CMS-07). */
    POST_IMAGE_ALT_MISSING(HttpStatus.CONFLICT);

    private final HttpStatus status;

    PostErrorCode(HttpStatus status) {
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
