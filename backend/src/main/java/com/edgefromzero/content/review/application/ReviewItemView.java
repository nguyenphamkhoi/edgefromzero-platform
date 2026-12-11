package com.edgefromzero.content.review.application;

import com.edgefromzero.content.post.application.AuthorView;
import com.edgefromzero.content.post.application.TopicView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Post in review with what it is compared to (ADM-07): {@code base} is the last published Revision, null for a Post
 * that never was published.
 */
public record ReviewItemView(ReviewPost post, @Nullable ReviewBase base) {

    /** The Post as submitted; {@code revisionNumber} and {@code submittedAt} are the newest {@code SUBMIT} Revision's. */
    public record ReviewPost(
            UUID id,
            String title,
            String excerpt,

            @Schema(allowableValues = {"article", "show-notes", "gotcha"})
            String kind,

            @Nullable String errorText,
            List<TopicView> topics,
            String bodyHtml,
            @Nullable String coverKey,
            @Nullable String coverAlt,
            @Nullable String youtubeId,
            @Nullable String repoRef,
            @Nullable AuthorView author,
            @Nullable Integer revisionNumber,
            Instant submittedAt,
            long version) {}

    /** The last published Revision's title, Excerpt and body. */
    public record ReviewBase(int revisionNumber, String title, String excerpt, String bodyHtml, Instant createdAt) {}
}
