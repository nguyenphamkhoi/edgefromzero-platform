package com.edgefromzero.forum.subscription.application;

import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Persistence of {@code forum.subscriptions} and {@code forum.member_settings}; every row is one Member's own. */
public interface SubscriptionStore {

    /** The Member's row for the target, if any. */
    Optional<WatchLevel> levelOf(UUID userId, TargetType type, UUID targetId);

    /** Writes the Member's level for the target, replacing their row if one exists. */
    void save(UUID userId, TargetType type, UUID targetId, WatchLevel level, Instant now);

    /** Writes the row only when the Member has none for the target; false when a row was already there. */
    boolean insertIfAbsent(UUID userId, TargetType type, UUID targetId, WatchLevel level, Instant now);

    /** Deletes the Member's row for the target; false when there was none. */
    boolean delete(UUID userId, TargetType type, UUID targetId);

    /**
     * The Members whose effective level of the Thread is {@code WATCHING}: a Thread row {@code WATCHING}, or no Thread
     * row and a Category row {@code WATCHING}. Each Member once.
     */
    Set<UUID> watchersOf(UUID threadId, UUID categoryId);

    /**
     * The Members among {@code userIds} whose effective level of the Thread is {@code MUTED}: a Thread row
     * {@code MUTED}, or no Thread row and a Category row {@code MUTED} (FRM-05).
     */
    Set<UUID> mutedAmong(UUID threadId, UUID categoryId, Set<UUID> userIds);

    /** The Member's Auto-watch setting; empty without a row (the default applies). */
    Optional<Boolean> autoWatchOf(UUID userId);

    void saveAutoWatch(UUID userId, boolean autoWatch, Instant now);

    /** Deletes every subscription row and the settings row of the Member (account deletion); how many rows went. */
    int deleteOfUser(UUID userId);

    /**
     * The Member's subscription rows whose target still exists, for their data export: Threads by number, Categories by
     * Slug, Threads first.
     */
    List<ExportedSubscription> subscriptionsOf(UUID userId);

    /**
     * A subscription in the data export.
     *
     * @param target the Thread's number or the Category's Slug
     */
    record ExportedSubscription(TargetType targetType, String target, WatchLevel level, Instant updatedAt) {}
}
