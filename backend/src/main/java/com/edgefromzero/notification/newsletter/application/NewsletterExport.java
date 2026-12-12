package com.edgefromzero.notification.newsletter.application;

import com.edgefromzero.notification.newsletter.application.NewsletterSubscriberStore.ExportedSubscription;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The newsletter part of a member's data export (Phase 2 plan decision 33): the Subscriber rows linked to the account
 * with their status. Never a token hash.
 */
@Component
public class NewsletterExport {

    private final NewsletterSubscriberStore store;

    NewsletterExport(NewsletterSubscriberStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedSubscription> subscriptionsOf(UUID userId) {
        return store.allOf(userId);
    }
}
