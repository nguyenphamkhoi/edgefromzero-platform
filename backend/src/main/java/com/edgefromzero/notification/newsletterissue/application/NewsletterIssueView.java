package com.edgefromzero.notification.newsletterissue.application;

import com.edgefromzero.notification.newsletterissue.domain.IssueStatus;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * An issue with its progress (NTF-07): {@code queuedCount} sends written, {@code sentCount} sends whose delivery was
 * sent, {@code failedCount} sends whose delivery failed or was discarded. Once {@code SENT}, {@code sentCount} is the
 * count kept on the issue.
 */
public record NewsletterIssueView(
        UUID id,
        String subject,
        String bodyHtml,
        @Nullable UUID postId,
        IssueStatus status,
        int recipientCount,
        int queuedCount,
        int sentCount,
        int failedCount,
        @Nullable Instant startedAt,
        @Nullable Instant finishedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    static NewsletterIssueView of(StoredIssue issue, IssueProgress progress) {
        var sent = issue.status() == IssueStatus.SENT ? Math.max(issue.sentCount(), progress.sent()) : progress.sent();
        return new NewsletterIssueView(
                issue.id(),
                issue.subject(),
                issue.bodyHtml(),
                issue.postId(),
                issue.status(),
                issue.recipientCount(),
                progress.queued(),
                sent,
                progress.failed(),
                issue.startedAt(),
                issue.finishedAt(),
                issue.version(),
                issue.createdAt(),
                issue.updatedAt());
    }
}
