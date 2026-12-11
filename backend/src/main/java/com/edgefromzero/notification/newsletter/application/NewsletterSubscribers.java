package com.edgefromzero.notification.newsletter.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The confirmed Subscribers, for the sender of Newsletter issues (hand-over to NTF-07): id-ordered pages, so a send can
 * resume after the last id it queued. Addresses are never logged.
 */
@Component
public class NewsletterSubscribers {

    /** The most rows one page returns. */
    public static final int MAX_LIMIT = 1000;

    private final NewsletterSubscriberStore store;
    private final Clock clock;

    public NewsletterSubscribers(NewsletterSubscriberStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /**
     * One-click unsubscribe from an issue (NTF-07): the row becomes {@code UNSUBSCRIBED}, so the next issue skips it;
     * repeating it changes nothing. Runs in the caller's transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void unsubscribe(UUID subscriberId) {
        store.unsubscribeById(subscriberId, clock.instant());
    }

    /**
     * Confirmed Subscribers with an id greater than {@code afterId} ({@code null} for the first page), in id order, at
     * most {@code limit} (1 to {@link #MAX_LIMIT}; anything else is a programming error).
     */
    @Transactional(readOnly = true)
    public List<ConfirmedSubscriber> confirmedAfter(@Nullable UUID afterId, int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be 1 to " + MAX_LIMIT);
        }
        return store.confirmedAfter(afterId, limit);
    }
}
