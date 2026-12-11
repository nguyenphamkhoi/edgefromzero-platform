package com.edgefromzero.forum.facade;

/**
 * Forum figures for the dashboard (ADM-03): read only, one query per figure; the caller needs {@code DASHBOARD_VIEW}.
 * FRM-12 adds the open Reports.
 */
public interface ForumStats {

    /** Days counted by {@link #lastSevenDays()}. */
    int DAYS = 7;

    /**
     * Visible, not deleted Threads and Replies created in the last {@link #DAYS} days by the injected clock (from
     * {@code now - 7 days} to {@code now}, both included). A Reply is counted by its own status.
     */
    ForumCounts lastSevenDays();

    record ForumCounts(long threads, long replies) {}
}
