package com.edgefromzero.content.series.domain;

import com.edgefromzero.content.post.domain.Slugs;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A Series (CMS-04): an ordered list of Lessons, each a Post. Positions are the list's order from 1, so they run 1…k
 * without gaps after every place and remove. The Slug is set once, at creation, and never changes. Immutable: every
 * change answers a new Series.
 */
public record Series(
        UUID id,
        String slug,
        String title,
        String description,
        SeriesStatus status,
        List<Lesson> lessons,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    public static final int SLUG_MAX = 80;
    public static final int TITLE_MAX = 120;
    public static final int DESCRIPTION_MAX = 500;

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    public Series {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(slug, "slug");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        title = title(title);
        description = description(description);
        lessons = List.copyOf(lessons);
        if (lessons.stream().map(Lesson::postId).distinct().count() != lessons.size()) {
            throw new IllegalArgumentException("A Post is a Lesson of a Series at most once.");
        }
    }

    /** A new Series without Lessons; {@code slug} as given (checked) or, when null, the base Slug of the title. */
    public static Series create(
            UUID id, String slug, String title, String description, SeriesStatus status, Instant now) {
        return new Series(
                id,
                slug == null ? slugOf(title) : checkedSlug(slug),
                title,
                description,
                status,
                List.of(),
                now,
                now,
                0);
    }

    /**
     * The first Slug tried for a title (Phase 2 decision 15): lower case, every run outside {@code [a-z0-9]} one
     * {@code -}, at most 80 characters; refused when the title has no letter or digit. A clash adds {@code -2},
     * {@code -3} … through {@link Slugs#candidate(String, int)}.
     */
    public static String slugOf(String title) {
        var slug = Slugs.of(title(title));
        if (slug.length() > SLUG_MAX) {
            slug = Slugs.of(slug.substring(0, SLUG_MAX));
        }
        if (slug.isEmpty()) {
            throw new SeriesRejectedException("title needs at least one letter or digit (a-z, 0-9) for its slug.");
        }
        return slug;
    }

    /** A given Slug: {@code ^[a-z0-9]+(-[a-z0-9]+)*$}, at most 80 characters. */
    public static String checkedSlug(String slug) {
        if (slug.length() > SLUG_MAX || !SLUG.matcher(slug).matches()) {
            throw new SeriesRejectedException(
                    "slug must be lower-case letters and digits joined by single dashes, at most 80 characters.");
        }
        return slug;
    }

    /** The Series with a new title, description and status; the Slug and the Lessons stay. */
    public Series edit(String newTitle, String newDescription, SeriesStatus newStatus, Instant now) {
        Objects.requireNonNull(newStatus, "status");
        return new Series(id, slug, newTitle, newDescription, newStatus, lessons, createdAt, now, version);
    }

    /** True when the Post is one of the Lessons. */
    public boolean contains(UUID postId) {
        return position(postId) > 0;
    }

    /** The position of the Post from 1; 0 when it is not a Lesson here. */
    public int position(UUID postId) {
        for (int i = 0; i < lessons.size(); i++) {
            if (lessons.get(i).postId().equals(postId)) {
                return i + 1;
            }
        }
        return 0;
    }

    /**
     * Puts the Post at {@code position} (from 1): adds it, or moves it inside this Series. A position above the count
     * (after taking the Post out) puts it last; below 1 is refused. A Lesson already here keeps its {@code createdAt}.
     */
    public Series place(UUID postId, int position, Instant now) {
        Objects.requireNonNull(postId, "postId");
        if (position < 1) {
            throw new SeriesRejectedException("position must be 1 or more.");
        }
        var list = new ArrayList<Lesson>(lessons.size() + 1);
        Lesson moved = null;
        for (var lesson : lessons) {
            if (lesson.postId().equals(postId)) {
                moved = lesson;
            } else {
                list.add(lesson);
            }
        }
        var index = Math.min(position, list.size() + 1) - 1;
        list.add(index, moved == null ? new Lesson(postId, now) : moved);
        return withLessons(list, now);
    }

    /** The Series without the Post; the later Lessons move up one place. Refused when the Post is not a Lesson here. */
    public Series remove(UUID postId, Instant now) {
        if (!contains(postId)) {
            throw new IllegalArgumentException("The Post is not a Lesson of this Series.");
        }
        return withLessons(
                lessons.stream()
                        .filter(lesson -> !lesson.postId().equals(postId))
                        .toList(),
                now);
    }

    private Series withLessons(List<Lesson> list, Instant now) {
        return new Series(id, slug, title, description, status, list, createdAt, now, version);
    }

    private static String title(String value) {
        var stripped = value == null ? "" : value.strip();
        if (stripped.isEmpty()) {
            throw new SeriesRejectedException("title must not be blank.");
        }
        if (stripped.length() > TITLE_MAX) {
            throw new SeriesRejectedException("title must be at most 120 characters.");
        }
        return stripped;
    }

    private static String description(String value) {
        var stripped = value == null ? "" : value.strip();
        if (stripped.length() > DESCRIPTION_MAX) {
            throw new SeriesRejectedException("description must be at most 500 characters.");
        }
        return stripped;
    }
}
