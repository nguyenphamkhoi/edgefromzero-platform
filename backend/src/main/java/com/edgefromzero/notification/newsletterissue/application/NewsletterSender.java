package com.edgefromzero.notification.newsletterissue.application;

import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.email.domain.DailyCap;
import com.edgefromzero.notification.email.domain.DeliveryScope;
import com.edgefromzero.notification.email.domain.EmailPriority;
import com.edgefromzero.notification.email.domain.SeedTemplates;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * One round of job {@code notification.newsletter-sender} (NTF-07): for the {@code SENDING} issue, queues the next
 * confirmed subscribers, at most the day's remaining cap (the daily limit less the emails sent today and the newsletter
 * deliveries still pending), so a large list takes several days and nothing waits in the queue for long. Each
 * subscriber gets one short transaction holding its send row and its delivery; the send's primary key makes a rerun, or
 * a second round at the same time, queue each subscriber once. A subscriber who left is skipped. The issue becomes
 * {@code SENT} once no subscriber is left to queue and every queued delivery ended.
 */
@Service
public class NewsletterSender {

    /** The most subscribers one round reads. */
    static final int ROUND = 500;

    private static final int PAGE = 100;

    private final NewsletterIssueStore store;
    private final EmailDeliveryService deliveries;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final int dailyLimit;
    private final String siteUrl;

    NewsletterSender(
            NewsletterIssueStore store,
            EmailDeliveryService deliveries,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${platform.mail.daily-limit:90}") int dailyLimit,
            @Value("${platform.public-url}") String publicUrl) {
        this.store = store;
        this.deliveries = deliveries;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.dailyLimit = dailyLimit;
        this.siteUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** Runs one round; returns how many subscribers it queued. */
    public int queueRound() {
        var issue = transactions.execute(status -> store.findSending().orElse(null));
        if (issue == null) {
            return 0;
        }
        var slots = Math.min(
                ROUND,
                transactions.execute(status -> DailyCap.remaining(
                        store.sentToday(clock.instant()) + store.pendingNewsletterDeliveries(), dailyLimit)));
        var variables = NewsletterIssues.variablesOf(issue, "", siteUrl);
        var queued = 0;
        var cursor = transactions.execute(status -> store.lastQueued(issue.id()).orElse(null));
        while (queued < slots) {
            var after = cursor;
            var limit = Math.min(PAGE, slots - queued);
            var page = transactions.execute(status -> store.confirmedAfter(after, issue.startedAt(), limit));
            if (page.isEmpty()) {
                break;
            }
            for (var subscriberId : page) {
                if (queueOne(issue.id(), subscriberId, variables)) {
                    queued++;
                }
                cursor = subscriberId;
            }
        }
        finishIfDone(issue);
        return queued;
    }

    private boolean queueOne(UUID issueId, UUID subscriberId, Map<String, Object> variables) {
        return Boolean.TRUE.equals(transactions.execute(status -> {
            var address = store.confirmedAddress(subscriberId);
            if (address.isEmpty()) {
                return false;
            }
            var deliveryId = deliveries.enqueue(
                    address.get(),
                    null,
                    SeedTemplates.NEWSLETTER_ISSUE,
                    variables,
                    EmailPriority.NEWSLETTER,
                    DeliveryScope.newsletter(subscriberId));
            if (!store.insertSend(issueId, subscriberId, deliveryId, clock.instant())) {
                status.setRollbackOnly();
                return false;
            }
            return true;
        }));
    }

    private void finishIfDone(StoredIssue issue) {
        transactions.executeWithoutResult(status -> {
            var cursor = store.lastQueued(issue.id()).orElse(null);
            if (!store.confirmedAfter(cursor, issue.startedAt(), 1).isEmpty()) {
                return;
            }
            var progress = store.progressOf(List.of(issue.id())).getOrDefault(issue.id(), IssueProgress.NONE);
            if (progress.pending() == 0) {
                store.finish(issue.id(), progress.sent(), clock.instant());
            }
        });
    }
}
