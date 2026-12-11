package com.edgefromzero.forum.subscription.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The member's subscriptions and forum settings for their data export (IDN-12, decision 33). */
@Service
public class SubscriptionExport {

    private final SubscriptionStore store;

    public SubscriptionExport(SubscriptionStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<SubscriptionStore.ExportedSubscription> subscriptionsOf(UUID userId) {
        return store.subscriptionsOf(userId);
    }

    /** The effective settings (the defaults without a row). */
    @Transactional(readOnly = true)
    public ForumSettings.ForumSettingsView settingsOf(UUID userId) {
        return new ForumSettings.ForumSettingsView(store.autoWatchOf(userId).orElse(Subscriptions.AUTO_WATCH_DEFAULT));
    }
}
