package com.edgefromzero.forum.facade;

/**
 * Forum figures for the dashboard (ADM-03): read only, one query per figure; the caller needs {@code DASHBOARD_VIEW}
 * for the 7-day counts and {@code MODERATION_QUEUE} for the open Reports.
 */
public interface ForumStats {

    /** Days counted by {@link #lastSevenDays()}. */
    int DAYS = 7;

    /**
     * Visible, not deleted Threads and Replies created in the last {@link #DAYS} days by the injected clock (from
     * {@code now - 7 days} to {@code now}, both included). A Reply is counted by its own status.
     */
    ForumCounts lastSevenDays();

    /** Reports still waiting for a Report decision: {@code forum.reports} rows with {@code status = 'OPEN'}. */
    long openReports();

    record ForumCounts(long threads, long replies) {}
}
