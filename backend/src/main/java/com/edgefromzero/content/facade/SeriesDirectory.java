package com.edgefromzero.content.facade;

import java.util.Optional;

/**
 * MIG-03 (ADR 0034): a Series as its public page shows it, for the head tags of {@code /series/<slug>/}. Reads only;
 * Lessons count only while their Post is {@code PUBLISHED}, so a Series whose Lessons are all Drafts is unknown here,
 * as an unknown Slug is.
 */
public interface SeriesDirectory {

    /** The Series with {@code slug} when it has at least one Published Lesson, in one query; else empty. */
    Optional<PublishedSeries> findPublished(String slug);

    /**
     * A Series with Published Lessons.
     *
     * @param description may be empty (never null)
     * @param publishedLessons the count of its Lessons whose Post is Published, at least 1
     */
    record PublishedSeries(String slug, String title, String description, int publishedLessons) {}
}
