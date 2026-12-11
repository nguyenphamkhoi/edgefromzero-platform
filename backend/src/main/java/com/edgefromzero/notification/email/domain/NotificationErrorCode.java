package com.edgefromzero.notification.email.domain;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the notification module. */
public enum NotificationErrorCode implements ErrorCode {
    TEMPLATE_INVALID(HttpStatus.BAD_REQUEST),
    /** A retry or a discard of a delivery that is not {@code FAILED} (ADM-06). */
    DELIVERY_STATE_INVALID(HttpStatus.CONFLICT);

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
