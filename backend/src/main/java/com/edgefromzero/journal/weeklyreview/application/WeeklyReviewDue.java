package com.edgefromzero.journal.weeklyreview.application;

import java.util.UUID;

/**
 * The payload of {@code journal.weekly-review.due} v1 (ARCHITECTURE 6.4, Phase 3 plan decision 27): the review's id,
 * its owner and the ISO week only; never figures, money or text (ADR 0024).
 */
public record WeeklyReviewDue(UUID reviewId, UUID userId, String isoWeek) {

    public static final String TYPE = "journal.weekly-review.due";
    public static final int VERSION = 1;
}
