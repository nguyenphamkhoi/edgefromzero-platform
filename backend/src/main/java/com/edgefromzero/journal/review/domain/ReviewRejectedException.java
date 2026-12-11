package com.edgefromzero.journal.review.domain;

/** A Review's fields break a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class ReviewRejectedException extends RuntimeException {

    public ReviewRejectedException(String message) {
        super(message);
    }
}
