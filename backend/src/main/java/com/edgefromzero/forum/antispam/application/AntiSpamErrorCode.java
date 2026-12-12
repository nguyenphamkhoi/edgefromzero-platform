package com.edgefromzero.forum.antispam.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the forum's anti-spam rules (FRM-14, ADR 0012). */
public enum AntiSpamErrorCode implements ErrorCode {
    /** A post holds more links than the author's trust level allows. */
    LINK_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST),
    /** A post holds an image below the trust level that may post images. */
    IMAGES_NOT_ALLOWED(HttpStatus.BAD_REQUEST),
    /** The same {@code IMAGES_NOT_ALLOWED} code on the image upload, where the answer is 403 instead of 400. */
    UPLOAD_IMAGES_NOT_ALLOWED(HttpStatus.FORBIDDEN, "IMAGES_NOT_ALLOWED"),
    /** A post embeds a YouTube video below the trust level that may embed videos. */
    VIDEO_NOT_ALLOWED(HttpStatus.BAD_REQUEST),
    /** An approval or rejection of a post that no longer waits for one. */
    NOT_PENDING(HttpStatus.CONFLICT);

    private final HttpStatus status;
    private final String code;

    AntiSpamErrorCode(HttpStatus status) {
        this(status, null);
    }

    AntiSpamErrorCode(HttpStatus status, String code) {
        this.status = status;
        this.code = code;
    }

    @Override
    public String code() {
        return code == null ? name() : code;
    }

    @Override
    public HttpStatus status() {
        return status;
    }
}
