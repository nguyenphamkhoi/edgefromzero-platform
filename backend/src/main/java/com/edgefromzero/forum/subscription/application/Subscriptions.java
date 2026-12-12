package com.edgefromzero.forum.subscription.application;

import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Watch rows written by the forum itself, not by the Member's own request (FRM-10). No permission check and no token:
 * the callers are the forum's own writes (a new Thread, a new Reply) and its subscribers' system context (CMS-08 makes a
 * post's author Watching on the Discussion thread, Phase 2 decisions 18 and 39). Each joins the caller's transaction.
 * An explicit row of the Member ({@code NORMAL}, {@code MUTED}, or a {@code WATCHING} already there) is always kept.
 */
@Service
public class Subscriptions {

    /** Auto-watch without a {@code member_settings} row. */
    public static final boolean AUTO_WATCH_DEFAULT = true;

    private final SubscriptionStore store;
    private final Clock clock;

    public Subscriptions(SubscriptionStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /**
     * Sets the Thread to {@code WATCHING} for the Member only when they have no row for it.
     *
     * @return true when the row was written
     */
    @Transactional
    public boolean watch(UUID userId, UUID threadId) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(threadId, "threadId");
        return store.insertIfAbsent(userId, TargetType.THREAD, threadId, WatchLevel.WATCHING, clock.instant());
    }

    /**
     * Auto-watch: when the Member's setting is on (the default), {@link #watch}es the Thread they just started or
     * replied to, in the same transaction.
     *
     * @return true when a row was written
     */
    @Transactional
    public boolean autoWatch(UUID userId, UUID threadId) {
        if (!store.autoWatchOf(userId).orElse(AUTO_WATCH_DEFAULT)) {
            return false;
        }
        return watch(userId, threadId);
    }
}
