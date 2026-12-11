package com.edgefromzero.content.series.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** A Series as every visitor reads it ({@code /series/<slug>/}, CMS-04): its Published Lessons only, in order. */
public record PublicSeries(
        String slug,
        String title,
        String description,

        @Schema(allowableValues = {"ongoing", "completed"}) String status,

        List<PublicLesson> lessons) {}
