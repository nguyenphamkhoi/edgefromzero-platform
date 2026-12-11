package com.edgefromzero.notification.newsletterissue.application;

import com.edgefromzero.notification.newsletterissue.domain.IssueStatus;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** An issue in the archive list, without its body. */
public record NewsletterIssueListItem(
        UUID id,
        String subject,
        IssueStatus status,
        int recipientCount,
        int queuedCount,
        int sentCount,
        int failedCount,
        @Nullable Instant startedAt,
        @Nullable Instant finishedAt,
        Instant createdAt) {

    static NewsletterIssueListItem of(NewsletterIssueView view) {
        return new NewsletterIssueListItem(
                view.id(),
                view.subject(),
                view.status(),
                view.recipientCount(),
                view.queuedCount(),
                view.sentCount(),
                view.failedCount(),
                view.startedAt(),
                view.finishedAt(),
                view.createdAt());
    }
}
