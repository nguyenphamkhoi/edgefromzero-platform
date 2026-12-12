package com.edgefromzero.journal.weeklyreview.application;

import java.time.Instant;
import org.springframework.lang.Nullable;

/** One Weekly review in the owner's list: its week, the snapshot's Trade count and total R, whether it is completed. */
public record WeeklyReviewSummary(
        String isoWeek, int tradeCount, @Nullable String totalR, boolean completed, Instant createdAt) {}
