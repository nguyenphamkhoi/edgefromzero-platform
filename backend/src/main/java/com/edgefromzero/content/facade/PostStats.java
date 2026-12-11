package com.edgefromzero.content.facade;

import java.time.LocalDate;

/**
 * Post figures for the dashboard (ADM-03, built by CMS-13). Each method is one query; the caller needs
 * {@code DASHBOARD_VIEW}.
 */
public interface PostStats {

    /** The number of Posts in each status. */
    PostCounts counts();

    /** The Views of every Post on the UTC days {@code from} to {@code to}, both included (daily totals plus raw rows). */
    long views(LocalDate from, LocalDate to);

    /** The number of Posts per status. */
    record PostCounts(long draft, long inReview, long scheduled, long published, long unpublished) {}
}
