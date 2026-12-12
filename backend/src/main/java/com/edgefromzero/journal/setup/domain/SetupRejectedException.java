package com.edgefromzero.journal.setup.domain;

/** A Setup's fields break a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class SetupRejectedException extends RuntimeException {

    public SetupRejectedException(String message) {
        super(message);
    }
}
