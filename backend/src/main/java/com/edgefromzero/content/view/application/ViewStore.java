package com.edgefromzero.content.view.application;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Views of Posts (CMS-13): raw rows of a day, daily totals, the day's salts, and the figures staff read. */
public interface ViewStore {

    /** The id of the Published Post holding {@code slug}; empty for any other status or an unknown Slug. */
    Optional<UUID> findPublishedPostId(String slug);

    /**
     * The salt of {@code day}: {@code candidate} is stored when the day has none yet ({@code ON CONFLICT DO NOTHING}),
     * then the stored one is read back, so concurrent first pings of a day share one salt. Empty only when the roll-up
     * deleted the day's salt between the two statements (the day is over).
     */
    Optional<byte[]> saltOf(LocalDate day, byte[] candidate);

    /** One raw row; the same Post, day and hash a second time is a no-op. */
    void recordView(UUID postId, LocalDate day, String visitorHash);

    /**
     * Moves at most {@code batch} raw rows of days before {@code today} into the daily totals in one statement (delete
     * returning, grouped insert, add on conflict); the number of raw rows moved.
     */
    int rollUpBefore(LocalDate today, int batch);

    /** Deletes the salts of days before {@code today}; the number deleted. */
    int deleteSaltsBefore(LocalDate today);

    /** Each given Post's views (daily totals plus raw rows) in one grouped query; a Post without views is absent. */
    Map<UUID, Long> totalsOf(Collection<UUID> postIds);

    /** The views of every Post on the days {@code from} to {@code to}, both included. */
    long viewsBetween(LocalDate from, LocalDate to);

    /** The number of Posts per status name ({@code DRAFT} …); a status without Posts is absent. */
    Map<String, Long> countPostsByStatus();
}
