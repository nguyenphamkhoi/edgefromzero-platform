package com.edgefromzero.content.series.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A Series as an Author edits it (CMS-04): every Lesson in order, Drafts included, each with its Post's status. */
public record SeriesDetail(
        UUID id,
        String slug,
        String title,
        String description,

        @Schema(allowableValues = {"ongoing", "completed"}) String status,

        List<SeriesLessonView> lessons,
        Instant createdAt,
        Instant updatedAt) {}
