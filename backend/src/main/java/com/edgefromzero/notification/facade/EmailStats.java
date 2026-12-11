package com.edgefromzero.notification.facade;

/**
 * Email figures for the dashboard (ADM-03): read only, one query per figure; the caller needs {@code EMAIL_HEALTH}.
 */
public interface EmailStats {

    /**
     * {@code sentToday}: the emails counted against the Daily cap on the UTC day of the injected clock (0 without a
     * row); {@code dailyLimit}: {@code MAIL_DAILY_LIMIT}; {@code failed}: deliveries in {@code FAILED}.
     */
    EmailCounts counts();

    record EmailCounts(long sentToday, int dailyLimit, long failed) {}
}
