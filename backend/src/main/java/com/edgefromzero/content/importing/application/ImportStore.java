package com.edgefromzero.content.importing.application;

import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostRevision;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What the import reads and writes of the content schema beyond the Post, Topic, Series and image stores: a Post with
 * its Source hash, every column of an imported Post, the newest {@code IMPORT} Revision, and the Lessons with their
 * source place ({@code series_lessons.source_position}, {@code source_date}).
 */
public interface ImportStore {

    /** A stored Post and its Source hash, null for a Post made on the platform. */
    record ImportedPost(Post post, String sourceHash) {}

    /**
     * A Lesson of a Series: its Post, position, the source place an import gave it (both null for a Lesson placed by
     * hand), the Post's Slug and when the Lesson was created.
     */
    record LessonSource(
            UUID postId, int position, Integer sourcePosition, Instant sourceDate, String slug, Instant createdAt) {

        public boolean imported() {
            return sourcePosition != null;
        }
    }

    /** A Lesson of the Post, with its Series. */
    record PostLesson(UUID seriesId, LessonSource lesson) {}

    Optional<ImportedPost> findBySlug(String slug);

    /** The Post's newest {@code IMPORT} Revision. */
    Optional<PostRevision> newestImport(UUID postId);

    /**
     * Inserts the Post with every column (status, dates, Slug freeze, Source hash). Throws
     * {@link com.edgefromzero.content.post.application.SlugTakenException} when the Slug is taken meanwhile.
     */
    void insert(Post post, String sourceHash, String actor);

    /** Writes every column of the Post when its stored version is {@code expectedVersion}; false when it is not. */
    boolean update(Post post, long expectedVersion, String sourceHash, String actor);

    /** The Lesson of the Post, if it is one. */
    Optional<PostLesson> lessonOf(UUID postId);

    /** The Series' Lessons in position order. */
    List<LessonSource> lessons(UUID seriesId);

    /**
     * Makes {@code ordered} the Series' exact Lessons, positions 1…n in list order, each with its source place; raises the
     * Series' version. The caller holds the Series row's lock.
     */
    void saveLessons(UUID seriesId, List<LessonSource> ordered, String actor, Instant at);
}
