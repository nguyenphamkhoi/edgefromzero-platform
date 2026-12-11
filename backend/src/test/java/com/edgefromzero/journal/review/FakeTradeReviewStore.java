package com.edgefromzero.journal.review;

import com.edgefromzero.journal.review.application.TradeReviewStore;
import com.edgefromzero.journal.review.domain.TradeReview;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * An in-memory {@link TradeReviewStore} with the owner filter; Trades are registered with {@link #addTrade}, and a
 * stored Review keeps its review and creation times as the real store's upsert does.
 */
public class FakeTradeReviewStore implements TradeReviewStore {

    private record OwnedTrade(UUID userId, TradeStatus status) {}

    public final Map<UUID, TradeReview> rows = new LinkedHashMap<>();
    private final Map<UUID, OwnedTrade> trades = new HashMap<>();

    public void addTrade(UUID userId, UUID tradeId, TradeStatus status) {
        trades.put(tradeId, new OwnedTrade(userId, status));
    }

    @Override
    public Optional<TradeStatus> findTradeStatus(UUID userId, UUID tradeId) {
        return Optional.ofNullable(trades.get(tradeId))
                .filter(trade -> trade.userId().equals(userId))
                .map(OwnedTrade::status);
    }

    @Override
    public Optional<TradeStatus> lockTrade(UUID userId, UUID tradeId) {
        return findTradeStatus(userId, tradeId);
    }

    @Override
    public Optional<TradeReview> find(UUID userId, UUID tradeId) {
        return Optional.ofNullable(rows.get(tradeId))
                .filter(review -> review.userId().equals(userId));
    }

    @Override
    public void save(TradeReview review) {
        var stored = rows.get(review.tradeId());
        rows.put(
                review.tradeId(),
                stored == null
                        ? review
                        : new TradeReview(
                                review.tradeId(),
                                review.userId(),
                                review.details(),
                                stored.reviewedAt(),
                                stored.createdAt(),
                                review.updatedAt()));
    }

    @Override
    public Set<UUID> reviewedAmong(UUID userId, Collection<UUID> tradeIds) {
        return rows.values().stream()
                .filter(review -> review.userId().equals(userId) && tradeIds.contains(review.tradeId()))
                .map(TradeReview::tradeId)
                .collect(Collectors.toSet());
    }

    @Override
    public List<TradeReview> findAllOf(UUID userId) {
        return rows.values().stream()
                .filter(review -> review.userId().equals(userId))
                .sorted(Comparator.comparing(TradeReview::reviewedAt))
                .toList();
    }

    @Override
    public int deleteAllOf(UUID userId) {
        var before = rows.size();
        rows.values().removeIf(review -> review.userId().equals(userId));
        return before - rows.size();
    }
}
