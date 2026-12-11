package com.edgefromzero.notification.email.domain;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the notification module. */
public enum NotificationErrorCode implements ErrorCode {
    TEMPLATE_INVALID(HttpStatus.BAD_REQUEST),
    /** A retry or a discard of a delivery that is not {@code FAILED} (ADM-06). */
    DELIVERY_STATE_INVALID(HttpStatus.CONFLICT),
    /** A channel the notification type does not offer, for example email for new posts (NTF-04). */
    CHANNEL_NOT_ALLOWED(HttpStatus.BAD_REQUEST),
    /** A template save with a version that is no longer the stored one (NTF-08). */
    TEMPLATE_VERSION_CONFLICT(HttpStatus.CONFLICT),
    /** A newsletter confirmation token that is unknown, used or expired (NTF-06). */
    NEWSLETTER_TOKEN_INVALID(HttpStatus.BAD_REQUEST),
    /** A Member subscribes to the newsletter without a verified, live address (NTF-06). */
    NEWSLETTER_EMAIL_UNVERIFIED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    NotificationErrorCode(HttpStatus status) {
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
