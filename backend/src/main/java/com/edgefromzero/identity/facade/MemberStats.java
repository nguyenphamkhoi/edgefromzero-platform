package com.edgefromzero.identity.facade;

/**
 * Member figures for the dashboard (ADM-03): read only, one query; the caller needs {@code DASHBOARD_VIEW}.
 */
public interface MemberStats {

    /** Days counted by {@link MemberCounts#newThisWeek()}. */
    int NEW_DAYS = 7;

    /**
     * Accounts not {@code DELETED}, and among them those created in the last {@link #NEW_DAYS} days by the injected
     * clock (from {@code now - 7 days} to {@code now}, both included).
     */
    MemberCounts counts();

    record MemberCounts(long total, long newThisWeek) {}
}
