package com.edgefromzero.content.post.application;

import org.springframework.lang.Nullable;

/**
 * The Series of a Published Post on its page (CMS-04): "lesson {@code position} of {@code total}", both counting
 * Published Lessons only, and the previous and next Published Lesson (null at either end).
 */
public record PostSeriesNav(
        String slug,
        String title,
        int position,
        int total,
        @Nullable LessonLink previous,
        @Nullable LessonLink next) {

    /** A neighbouring Published Lesson. */
    public record LessonLink(String slug, String title) {}
}
