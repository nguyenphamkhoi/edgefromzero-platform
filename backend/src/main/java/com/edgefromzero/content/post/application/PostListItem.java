package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.PostStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** A row of the staff Post list: a {@link PostView} without the body, with its Views (CMS-13). */
public record PostListItem(
        UUID id,
        String slug,
        String title,
        String excerpt,

        @Schema(allowableValues = {"article", "show-notes", "gotcha"})
        String kind,

        @Nullable String errorText,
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
        long views) {}
