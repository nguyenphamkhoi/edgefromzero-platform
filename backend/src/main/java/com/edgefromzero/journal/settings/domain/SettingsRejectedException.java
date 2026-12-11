package com.edgefromzero.journal.settings.domain;

/** A journal setting is out of its range; answered as {@code 400 VALIDATION_FAILED}. */
public class SettingsRejectedException extends RuntimeException {

    public SettingsRejectedException(String message) {
        super(message);
    }
}
