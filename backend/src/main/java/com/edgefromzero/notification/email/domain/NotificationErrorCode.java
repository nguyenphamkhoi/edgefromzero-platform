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
    NEWSLETTER_EMAIL_UNVERIFIED(HttpStatus.CONFLICT),
    /** A newsletter issue built from a Post that is not published (NTF-07). */
    POST_NOT_PUBLISHED(HttpStatus.CONFLICT),
    /** An edit of a newsletter issue that is no longer a draft (NTF-07). */
    ISSUE_NOT_EDITABLE(HttpStatus.CONFLICT),
    /** A send of a newsletter issue that is not a draft (NTF-07). */
    ISSUE_NOT_SENDABLE(HttpStatus.CONFLICT),
    /** A send while another newsletter issue is still sending (NTF-07). */
    ISSUE_SEND_IN_PROGRESS(HttpStatus.CONFLICT),
    /** A send with no confirmed subscriber (NTF-07). */
    NO_RECIPIENTS(HttpStatus.CONFLICT),
    /** A test send for an Administrator without a verified, usable address (NTF-07). */
    EMAIL_NOT_AVAILABLE(HttpStatus.CONFLICT),
    /** A Kit export that is not a CSV, has no email column, or no status column without {@code assumeConfirmed} (MIG-04). */
    NEWSLETTER_IMPORT_INVALID(HttpStatus.BAD_REQUEST),
    /** A Kit export with more than 50 000 rows (MIG-04). */
    NEWSLETTER_IMPORT_TOO_LARGE(HttpStatus.BAD_REQUEST);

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
