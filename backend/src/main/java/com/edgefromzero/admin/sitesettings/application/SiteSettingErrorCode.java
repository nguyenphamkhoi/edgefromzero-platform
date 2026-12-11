package com.edgefromzero.admin.sitesettings.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of the site settings (ADM-05). */
public enum SiteSettingErrorCode implements ErrorCode {
    /** An unknown key, a value of the wrong type or out of range, or a broken rule over several keys; names the key. */
    SETTING_INVALID(HttpStatus.BAD_REQUEST);

    private final HttpStatus status;

    SiteSettingErrorCode(HttpStatus status) {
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
