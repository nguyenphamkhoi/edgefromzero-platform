package com.edgefromzero.notification.email.domain;

import com.edgefromzero.common.error.BusinessException;

/** An email template that breaks the allowlist (answered as {@code 400 TEMPLATE_INVALID}; NTF-08). */
public class TemplateInvalidException extends BusinessException {

    public TemplateInvalidException(String message) {
        super(NotificationErrorCode.TEMPLATE_INVALID, message);
    }
}
