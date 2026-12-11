package com.edgefromzero.content.post.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * A Published Post in a public list (CMS-12). {@code displayTitle} is the Error text of a Gotcha and the title otherwise;
 * {@code coverUrl} is {@code /media/…} or null; {@code readingMinutes} is the Reading time.
 */
public record PostSummary(
        String slug,
        String title,
        String displayTitle,

        @Schema(allowableValues = {"article", "show-notes", "gotcha"})
        String kind,

        String excerpt,
        @Nullable String coverUrl,
        @Nullable String coverAlt,
        List<TopicView> topics,
        Instant publishedAt,
        int readingMinutes) {}
