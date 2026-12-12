package com.edgefromzero.journal.weeklyreview.domain;

/** A completed Weekly review keeps its snapshot; answered as {@code 409 WEEKLY_REVIEW_COMPLETED}. */
public class WeeklyReviewCompletedException extends RuntimeException {

    public WeeklyReviewCompletedException() {
        super("A completed weekly review keeps its figures; reopen it to recompute.");
    }
}
