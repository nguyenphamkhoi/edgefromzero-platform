package com.edgefromzero.journal.share;

import com.edgefromzero.journal.share.application.SharedTradeStore;
import com.edgefromzero.journal.share.domain.ShareStatus;
import com.edgefromzero.journal.share.domain.SharedTrade;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** An in-memory {@link SharedTradeStore} for unit tests; it knows no Trades. */
public class FakeSharedTradeStore implements SharedTradeStore {

    private final Map<UUID, SharedTrade> rows = new LinkedHashMap<>();

    @Override
    public Optional<TradeStatus> lockTrade(UUID userId, UUID tradeId) {
        return Optional.empty();
    }

    @Override
    public boolean sharedExists(UUID tradeId) {
        return rows.values().stream()
                .anyMatch(share -> tradeId.equals(share.tradeId()) && share.status() == ShareStatus.SHARED);
    }

    @Override
    public void insert(SharedTrade share) {
        rows.put(share.id(), share);
    }

    @Override
    public Optional<SharedTrade> find(UUID id) {
        return Optional.ofNullable(rows.get(id));
    }

    @Override
    public Optional<SharedTrade> lockOwned(UUID userId, UUID id) {
        return find(id).filter(share -> share.userId().equals(userId));
    }

    @Override
    public List<SharedTrade> lockSharedOfTrades(UUID userId, Collection<UUID> tradeIds) {
        return lockSharedOf(userId).stream()
                .filter(share -> tradeIds.contains(share.tradeId()))
                .toList();
    }

    @Override
    public List<SharedTrade> lockSharedOf(UUID userId) {
        return findAllOf(userId).stream()
                .filter(share -> share.status() == ShareStatus.SHARED)
                .toList();
    }

    @Override
    public void markUnshared(SharedTrade share) {
        rows.put(share.id(), share);
    }

    @Override
    public List<SharedTrade> pageOf(UUID userId, int page, int size) {
        return findAllOf(userId).stream().skip((long) page * size).limit(size).toList();
    }

    @Override
    public long count(UUID userId) {
        return findAllOf(userId).size();
    }

    @Override
    public List<SharedTrade> findAllOf(UUID userId) {
        return rows.values().stream()
                .filter(share -> share.userId().equals(userId))
                .sorted(Comparator.comparing(SharedTrade::sharedAt).reversed())
                .toList();
    }

    @Override
    public int deleteAllOf(UUID userId) {
        var before = rows.size();
        rows.values().removeIf(share -> share.userId().equals(userId));
        return before - rows.size();
    }
}
