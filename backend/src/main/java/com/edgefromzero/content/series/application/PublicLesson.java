package com.edgefromzero.content.series.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * A Published Lesson on the public Series page: {@code position} is its rank among the Published Lessons (from 1), the
 * other fields are its Post's as the Post list shows them.
 */
public record PublicLesson(
        int position,
        String slug,
        String title,
        String displayTitle,

        @Schema(allowableValues = {"article", "show-notes", "gotcha"})
        String kind,

        String excerpt,
        Instant publishedAt,
        int readingMinutes) {}
