package com.edgefromzero.content.review.application;

import com.edgefromzero.content.post.application.AuthorView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A row of the Review queue (ADM-07): {@code republication} is true when the Post was published before;
 * {@code revisionNumber} and {@code submittedAt} are the newest {@code SUBMIT} Revision's.
 */
public record ReviewQueueItem(
        UUID id,
        String title,

        @Schema(allowableValues = {"article", "show-notes", "gotcha"})
        String kind,

        String excerpt,
        @Nullable AuthorView author,
        Instant submittedAt,
        @Nullable Integer revisionNumber,
        boolean republication) {}
