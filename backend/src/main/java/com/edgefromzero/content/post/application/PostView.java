package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.PostStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Post as its editors see it ({@code /api/v1/posts}); {@code author} is null once the Author's account is gone.
 * {@code reviewComment} is the send-back Review comment while the Post is a Draft (CMS-03), else null.
 */
public record PostView(
        UUID id,
        String slug,
        String title,
        String excerpt,

        @Schema(allowableValues = {"article", "show-notes", "gotcha"})
        String kind,

        @Nullable String errorText,
        String bodyHtml,
        List<TopicView> topics,
        PostStatus status,
        @Nullable String coverKey,
        @Nullable String coverAlt,
        @Nullable String youtubeId,
        @Nullable String repoRef,
        @Nullable AuthorView author,
        @Nullable Instant publishedAt,
        @Nullable Instant scheduledAt,
        @Nullable Instant firstPublishedAt,
        boolean slugFrozen,
        @Nullable Instant updatedContentAt,
        Instant createdAt,
        Instant updatedAt,
        long version,
        @Nullable String reviewComment) {}
