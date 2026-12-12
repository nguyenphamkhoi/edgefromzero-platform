package com.edgefromzero.journal.mistake.domain;

/** A Mistake's fields or a Trade's Mistakes break a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class MistakeRejectedException extends RuntimeException {

    public MistakeRejectedException(String message) {
        super(message);
    }
}
