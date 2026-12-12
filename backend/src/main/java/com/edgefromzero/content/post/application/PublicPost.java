package com.edgefromzero.content.post.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Published Post as a guest reads it ({@code /api/v1/public/posts/{slug}}, CMS-12): the {@link PostSummary} fields
 * plus the body and its reading aids. {@code repoUrl} is the Repo tag's page in the trading repository, null without a
 * Repo tag; {@code updatedAt} is the last edit of the content after publishing, or null; {@code author} is null when the
 * Post has no Author any more (shown as the site). {@code series} (CMS-04) is absent when the Post is a Lesson of no
 * Series. {@code id} is the Post's id, which the signed-in Member's Reading progress names (CMS-14).
 */
public record PublicPost(
        UUID id,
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
        int readingMinutes,
        @Nullable String errorText,
        String bodyHtml,
        @Nullable String youtubeId,
        @Nullable String repoRef,
        @Nullable String repoUrl,
        @Nullable Instant updatedAt,
        @Nullable PublicAuthor author,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable PostSeriesNav series) {}
