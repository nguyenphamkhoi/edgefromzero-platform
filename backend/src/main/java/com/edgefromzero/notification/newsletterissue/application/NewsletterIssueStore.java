package com.edgefromzero.notification.newsletterissue.application;

import com.edgefromzero.notification.newsletterissue.domain.IssueStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * SQL of {@code newsletter_issues} and {@code newsletter_sends}, and the reads of {@code newsletter_subscribers} and
 * {@code email_deliveries} a send needs (NTF-07; all one schema). Every method runs in the caller's transaction.
 */
public interface NewsletterIssueStore {

    void insert(UUID id, String subject, String bodyHtml, @Nullable UUID postId, String actor, Instant now);

    Optional<StoredIssue> find(UUID id);

    /** A page of issues, newest first; {@code status} null for every status. */
    List<StoredIssue> page(@Nullable IssueStatus status, int page, int size);

    long count(@Nullable IssueStatus status);

    /** Rewrites a {@code DRAFT} with {@code version}; false when it is no longer that draft and version. */
    boolean updateDraft(UUID id, String subject, String bodyHtml, long version, String actor, Instant now);

    /**
     * {@code DRAFT} to {@code SENDING} with the recipient count, in one conditional statement; false when the issue is not
     * a {@code DRAFT}. While another issue is {@code SENDING} the partial unique index refuses it, which the caller learns
     * as {@link IssueSendInProgressException}.
     */
    boolean startSending(UUID id, int recipientCount, String actor, Instant now);

    /** The issue in {@code SENDING}, if there is one. */
    Optional<StoredIssue> findSending();

    /** The progress of each issue among {@code ids}, in one query; an issue without sends is absent. */
    Map<UUID, IssueProgress> progressOf(Collection<UUID> ids);

    /** {@code SENDING} to {@code SENT} with the final sent count; false when it was not {@code SENDING}. */
    boolean finish(UUID id, int sentCount, Instant now);

    /** The highest subscriber id already queued for the issue, the cursor of the sender job. */
    Optional<UUID> lastQueued(UUID issueId);

    /** Writes the send row; false when the subscriber is already queued for the issue (the primary key). */
    boolean insertSend(UUID issueId, UUID subscriberId, UUID deliveryId, Instant now);

    /** How many subscribers are {@code CONFIRMED} now. */
    int countConfirmed();

    /**
     * The ids of the next {@code CONFIRMED} subscribers after {@code afterId} (null: from the start) in id order,
     * confirmed no later than {@code confirmedBy}: a subscriber confirmed after the send started does not get the issue.
     */
    List<UUID> confirmedAfter(@Nullable UUID afterId, Instant confirmedBy, int limit);

    /** The subscriber's address while it is {@code CONFIRMED}, read with a share lock; empty once it left. */
    Optional<String> confirmedAddress(UUID subscriberId);

    /** Newsletter deliveries still {@code PENDING}, counted against the day's cap. */
    int pendingNewsletterDeliveries();

    /** Emails sent today (UTC), from {@code daily_mail_count}. */
    int sentToday(Instant now);

    /** How many {@code NEWSLETTER_ISSUE} deliveries without a scope (test sends) of {@code userId} exist since {@code since}. */
    int testSendsSince(UUID userId, Instant since);

    /** Thrown by {@link #startSending} when another issue is already sending. */
    class IssueSendInProgressException extends RuntimeException {
        public IssueSendInProgressException() {
            super("Another newsletter issue is sending");
        }
    }
}
