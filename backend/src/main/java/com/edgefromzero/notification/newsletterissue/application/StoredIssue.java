package com.edgefromzero.notification.newsletterissue.application;

import com.edgefromzero.notification.newsletterissue.domain.IssueStatus;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** One row of {@code notification.newsletter_issues}. */
public record StoredIssue(
        UUID id,
        String subject,
        String bodyHtml,
        @Nullable UUID postId,
        IssueStatus status,
        int recipientCount,
        int sentCount,
        @Nullable Instant startedAt,
        @Nullable Instant finishedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {}
