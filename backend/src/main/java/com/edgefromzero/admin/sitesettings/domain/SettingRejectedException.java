package com.edgefromzero.admin.sitesettings.domain;

/** A value, or a combination of values, the rules of a setting refuse; names the key the message is about. */
public class SettingRejectedException extends RuntimeException {

    private final String key;

    public SettingRejectedException(String key, String message) {
        super(message);
        this.key = key;
    }

    /** The setting the message is about (also an unknown name, exactly as given). */
    public String key() {
        return key;
    }
}
