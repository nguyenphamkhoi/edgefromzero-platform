package com.edgefromzero.content.progress.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Reading progress (CMS-14) over {@code content.reading_progress}: every method names the Member, so a read or a write
 * never reaches another Member's rows.
 */
public interface ReadingProgressStore {

    /** The status name of the Post ({@code PUBLISHED} …); empty for an unknown id. */
    Optional<String> statusOf(UUID postId);

    /** The id of the Series holding {@code slug}; empty for an unknown Slug. */
    Optional<UUID> findSeriesId(String slug);

    /** Marks the Post read; a row already there keeps its first {@code readAt} ({@code ON CONFLICT DO NOTHING}). */
    void mark(UUID member, UUID postId, Instant readAt);

    /** Deletes the Member's row of the Post, if any. */
    void unmark(UUID member, UUID postId);

    /**
     * One page of the Member's rows of Published Posts, newest {@code readAt} first; {@code seriesId} keeps that Series'
     * Lessons, {@code postId} one Post (each may be null).
     */
    List<ReadingProgressItem> pageOf(UUID member, UUID seriesId, UUID postId, int page, int size);

    /** The number of rows {@link #pageOf} would list over all pages. */
    long countOf(UUID member, UUID seriesId, UUID postId);

    /** Every row of the Member, Published or not, oldest first, for their data export. */
    List<ReadingProgressExport.ExportedReadingProgress> allOf(UUID member);

    /** Deletes every row of the Member; the number deleted. */
    int deleteOf(UUID member);
}
