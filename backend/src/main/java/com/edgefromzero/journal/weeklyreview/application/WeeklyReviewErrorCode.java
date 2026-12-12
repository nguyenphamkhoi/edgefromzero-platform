package com.edgefromzero.journal.weeklyreview.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Weekly reviews (JRN-11). */
public enum WeeklyReviewErrorCode implements ErrorCode {
    /** The caller has no review of this week (another Member's review included). */
    WEEKLY_REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** The caller already has a review of this week ({@code weekly_reviews_user_week_uq}). */
    WEEKLY_REVIEW_EXISTS(HttpStatus.CONFLICT),
    /** A completed review keeps its snapshot: reopen it to recompute. */
    WEEKLY_REVIEW_COMPLETED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    WeeklyReviewErrorCode(HttpStatus status) {
        this.status = status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public HttpStatus status() {
        return status;
    }
}
