package com.edgefromzero.admin.sitesettings.application;

import com.edgefromzero.common.error.BusinessException;

/** {@code 400 SETTING_INVALID}; the answer names {@link #key()} as the rejected field. */
public class SettingInvalidException extends BusinessException {

    private final String key;

    public SettingInvalidException(String key, String message) {
        super(SiteSettingErrorCode.SETTING_INVALID, message);
        this.key = key;
    }

    public String key() {
        return key;
    }
}
