package com.edgefromzero.content.series.application;

import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.series.domain.Series;
import com.edgefromzero.content.series.domain.SeriesStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code content.series} and {@code content.series_lessons}. */
public interface SeriesStore {

    /** A row of the staff list. */
    record ListRow(UUID id, String slug, String title, SeriesStatus status, int lessonCount) {}

    /** A Lesson with its Post's Slug, title and status, for the staff view. */
    record LessonRow(int position, UUID postId, String slug, String title, PostStatus status) {}

    /** A Published Lesson with what the public Series page shows of its Post. */
    record PublishedLessonRow(
            UUID postId,
            String slug,
            String title,
            String kind,
            String errorText,
            String excerpt,
            Instant publishedAt,
            String bodyText) {}

    /** A Published Lesson of the Series a Post belongs to, with that Series' Slug and title. */
    record NavRow(String seriesSlug, String seriesTitle, UUID postId, String slug, String title) {}

    Optional<Series> findById(UUID id);

    /** The Series with its Lessons, its row locked until the transaction ends ({@code FOR UPDATE}). */
    Optional<Series> lockById(UUID id);

    Optional<Series> findBySlug(String slug);

    /** The id of the Series the Post is a Lesson of. */
    Optional<UUID> seriesOfPost(UUID postId);

    boolean slugTaken(String slug);

    /** Throws {@link SeriesSlugTakenException} when {@code series_slug_uq} refuses the Slug. */
    void insert(Series series, String actor);

    /** Writes the title, description and status, raises the version by one. */
    void update(Series series, String actor);

    /**
     * Replaces the Series' Lessons with its list (positions from 1) and raises the version by one. Throws
     * {@link PostInOtherSeriesException} when {@code series_lessons_post_uq} refuses a Lesson.
     */
    void saveLessons(Series series, String actor);

    void delete(UUID id);

    /** One page ordered by title, then id. */
    List<ListRow> page(int page, int size);

    long count();

    /** Every Lesson in order, any Post status. */
    List<LessonRow> lessonsOf(UUID seriesId);

    /** The Published Lessons in order. */
    List<PublishedLessonRow> publishedLessons(UUID seriesId);

    /** The Published Lessons, in order, of the Series the Post is a Lesson of; empty when it is in none. */
    List<NavRow> publishedLessonsAround(UUID postId);
}
