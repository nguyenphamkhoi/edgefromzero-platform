package com.edgefromzero.journal.image;

import com.edgefromzero.journal.image.application.StorageUsageStore;
import com.edgefromzero.journal.image.application.TradeImageStore;
import com.edgefromzero.journal.image.domain.TradeImage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * In-memory {@link TradeImageStore} and {@link StorageUsageStore} with the owner filter; the Trades a member owns are
 * registered with {@link #addTrade}. The locking and the conditional {@code UPDATE} are tested against PostgreSQL.
 */
public class FakeTradeImageStore implements TradeImageStore, StorageUsageStore {

    private final Map<UUID, TradeImage> rows = new LinkedHashMap<>();
    private final Map<UUID, Long> usage = new HashMap<>();
    private final Set<String> trades = new HashSet<>();

    public void addTrade(UUID userId, UUID tradeId) {
        trades.add(userId + "/" + tradeId);
    }

    public List<TradeImage> rows() {
        return List.copyOf(rows.values());
    }

    public void setUsage(UUID userId, long bytes) {
        usage.put(userId, bytes);
    }

    @Override
    public boolean lockOwnedTrade(UUID userId, UUID tradeId) {
        return tradeExists(userId, tradeId);
    }

    @Override
    public boolean tradeExists(UUID userId, UUID tradeId) {
        return trades.contains(userId + "/" + tradeId);
    }

    @Override
    public int countOf(UUID userId, UUID tradeId) {
        return (int) rows.values().stream()
                .filter(image ->
                        image.userId().equals(userId) && image.tradeId().equals(tradeId))
                .count();
    }

    @Override
    public void insert(TradeImage image, String actor) {
        rows.put(image.id(), image);
    }

    @Override
    public Optional<TradeImage> findOwned(UUID userId, UUID id) {
        return Optional.ofNullable(rows.get(id)).filter(image -> image.userId().equals(userId));
    }

    @Override
    public List<TradeImage> listOf(UUID userId, UUID tradeId) {
        return rows.values().stream()
                .filter(image ->
                        image.userId().equals(userId) && image.tradeId().equals(tradeId))
                .sorted(Comparator.comparing(TradeImage::stage).thenComparing(TradeImage::createdAt))
                .toList();
    }

    @Override
    public void update(TradeImage image, String actor) {
        rows.put(image.id(), image);
    }

    @Override
    public Optional<TradeImage> deleteOwned(UUID userId, UUID id) {
        var found = findOwned(userId, id);
        found.ifPresent(image -> rows.remove(image.id()));
        return found;
    }

    @Override
    public List<TradeImage> deleteOfTrades(UUID userId, Collection<UUID> tradeIds) {
        var deleted = new ArrayList<TradeImage>();
        for (var tradeId : tradeIds) {
            deleted.addAll(listOf(userId, tradeId));
        }
        deleted.forEach(image -> rows.remove(image.id()));
        return deleted;
    }

    @Override
    public Set<UUID> tradesWithImages(UUID userId, Collection<UUID> tradeIds) {
        return tradeIds.stream()
                .filter(tradeId -> !listOf(userId, tradeId).isEmpty())
                .collect(Collectors.toSet());
    }

    @Override
    public List<TradeImage> findAllOf(UUID userId) {
        return rows.values().stream()
                .filter(image -> image.userId().equals(userId))
                .toList();
    }

    @Override
    public List<TradeImage> deleteAllOf(UUID userId) {
        var deleted = findAllOf(userId);
        deleted.forEach(image -> rows.remove(image.id()));
        return deleted;
    }

    @Override
    public boolean add(UUID userId, long bytes, long limit, Instant at) {
        var used = usage.getOrDefault(userId, 0L);
        if (used + bytes > limit) {
            return false;
        }
        usage.put(userId, used + bytes);
        return true;
    }

    @Override
    public void subtract(UUID userId, long bytes, Instant at) {
        usage.computeIfPresent(userId, (key, used) -> Math.max(0, used - bytes));
    }

    @Override
    public void deleteOf(UUID userId) {
        usage.remove(userId);
    }

    @Override
    public long used(UUID userId, String module) {
        return usage.getOrDefault(userId, 0L);
    }
}
