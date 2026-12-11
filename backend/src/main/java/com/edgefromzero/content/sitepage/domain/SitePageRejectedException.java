package com.edgefromzero.content.sitepage.domain;

/** A Site page change that breaks a field rule; the application answers it as {@code 400 VALIDATION_FAILED}. */
public class SitePageRejectedException extends RuntimeException {

    public SitePageRejectedException(String message) {
        super(message);
    }
}
