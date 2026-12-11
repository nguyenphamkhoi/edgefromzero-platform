package com.edgefromzero.content.redirect.domain;

/** A Redirect's path breaks the path rule; answered as {@code 400 VALIDATION_FAILED}. */
public class RedirectRejectedException extends RuntimeException {

    public RedirectRejectedException(String message) {
        super(message);
    }
}
