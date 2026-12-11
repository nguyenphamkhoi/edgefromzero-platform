package com.edgefromzero.notification.newsletterissue.domain;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;

/** An issue's subject or body that breaks a rule of NTF-07 ({@code 400 VALIDATION_FAILED}). */
public class IssueRejectedException extends BusinessException {

    public IssueRejectedException(String message) {
        super(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
