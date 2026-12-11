package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.RevisionReason;
import java.time.Instant;
import org.springframework.lang.Nullable;

/**
 * A row of a Post's revision list (CMS-03); {@code createdBy} is null once the account is gone or for a {@code system}
 * Revision.
 */
public record RevisionListItem(
        int number,
        RevisionReason reason,
        String title,
        Instant createdAt,
        @Nullable AuthorView createdBy,
        boolean hasReviewComment) {}
