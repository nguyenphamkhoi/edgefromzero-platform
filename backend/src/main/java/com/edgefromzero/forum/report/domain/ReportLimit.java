package com.edgefromzero.forum.report.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * At most {@link #MAX_PER_HOUR} Reports per Member in any hour, counted from their own rows (Phase 2 decision 22's way
 * of counting).
 */
public final class ReportLimit {

    public static final int MAX_PER_HOUR = 10;
    public static final Duration WINDOW = Duration.ofHours(1);

    private ReportLimit() {}

    /** The start of the window that ends at {@code now}. */
    public static Instant windowStart(Instant now) {
        return now.minus(WINDOW);
    }

    /**
     * Seconds until one more Report is allowed, given how many the Member filed in the window and when the oldest of
     * them was filed; 0 when one is allowed now.
     */
    public static long retryAfterSeconds(long filedInWindow, Instant oldestInWindow, Instant now) {
        if (filedInWindow < MAX_PER_HOUR) {
            return 0;
        }
        var free = oldestInWindow.plus(WINDOW);
        return Math.max(1, Duration.between(now, free).toSeconds() + 1);
    }
}
