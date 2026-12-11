package com.edgefromzero.content.series.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** A row of the staff Series list: {@code lessonCount} counts every Lesson, Drafts included. */
public record SeriesListItem(
        UUID id,
        String slug,
        String title,

        @Schema(allowableValues = {"ongoing", "completed"}) String status,

        int lessonCount) {}
