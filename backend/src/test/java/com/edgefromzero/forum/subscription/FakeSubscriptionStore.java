package com.edgefromzero.forum.subscription;

import com.edgefromzero.forum.subscription.application.SubscriptionStore;
import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** In-memory {@link SubscriptionStore} for the forum's unit tests; the export lists no target names. */
public class FakeSubscriptionStore implements SubscriptionStore {

    private record Key(UUID userId, TargetType type, UUID targetId) {}

    private final Map<Key, WatchLevel> rows = new HashMap<>();
    private final Map<UUID, Boolean> autoWatch = new HashMap<>();

    @Override
    public Optional<WatchLevel> levelOf(UUID userId, TargetType type, UUID targetId) {
        return Optional.ofNullable(rows.get(new Key(userId, type, targetId)));
    }

    @Override
    public void save(UUID userId, TargetType type, UUID targetId, WatchLevel level, Instant now) {
        rows.put(new Key(userId, type, targetId), level);
    }

    @Override
    public boolean insertIfAbsent(UUID userId, TargetType type, UUID targetId, WatchLevel level, Instant now) {
        return rows.putIfAbsent(new Key(userId, type, targetId), level) == null;
    }

    @Override
    public boolean delete(UUID userId, TargetType type, UUID targetId) {
        return rows.remove(new Key(userId, type, targetId)) != null;
    }

    @Override
    public Set<UUID> watchersOf(UUID threadId, UUID categoryId) {
        var watchers = new HashSet<UUID>();
        rows.forEach((key, level) -> {
            if (level != WatchLevel.WATCHING) {
                return;
            }
            if (key.type() == TargetType.THREAD && key.targetId().equals(threadId)) {
                watchers.add(key.userId());
            }
            if (key.type() == TargetType.CATEGORY
                    && key.targetId().equals(categoryId)
                    && !rows.containsKey(new Key(key.userId(), TargetType.THREAD, threadId))) {
                watchers.add(key.userId());
            }
        });
        return watchers;
    }

    @Override
    public Set<UUID> mutedAmong(UUID threadId, UUID categoryId, Set<UUID> userIds) {
        var muted = new HashSet<UUID>();
        for (var userId : userIds) {
            var threadRow = rows.get(new Key(userId, TargetType.THREAD, threadId));
            var level = threadRow != null ? threadRow : rows.get(new Key(userId, TargetType.CATEGORY, categoryId));
            if (level == WatchLevel.MUTED) {
                muted.add(userId);
            }
        }
        return muted;
    }

    @Override
    public Optional<Boolean> autoWatchOf(UUID userId) {
        return Optional.ofNullable(autoWatch.get(userId));
    }

    @Override
    public void saveAutoWatch(UUID userId, boolean value, Instant now) {
        autoWatch.put(userId, value);
    }

    @Override
    public int deleteOfUser(UUID userId) {
        var before = rows.size() + autoWatch.size();
        rows.keySet().removeIf(key -> key.userId().equals(userId));
        autoWatch.remove(userId);
        return before - rows.size() - autoWatch.size();
    }

    @Override
    public List<ExportedSubscription> subscriptionsOf(UUID userId) {
        var exported = new ArrayList<ExportedSubscription>();
        rows.forEach((key, level) -> {
            if (key.userId().equals(userId)) {
                exported.add(new ExportedSubscription(key.type(), key.targetId().toString(), level, Instant.EPOCH));
            }
        });
        return exported;
    }
}
