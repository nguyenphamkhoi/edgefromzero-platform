package com.edgefromzero.journal.weeklyreview.domain;

/** A Weekly review's texts break a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class WeeklyReviewRejectedException extends RuntimeException {

    public WeeklyReviewRejectedException(String message) {
        super(message);
    }
}
