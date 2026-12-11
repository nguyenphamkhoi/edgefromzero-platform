package com.edgefromzero.journal.plan;

import com.edgefromzero.journal.plan.application.TradePlanStore;
import com.edgefromzero.journal.plan.domain.TradePlan;
import com.edgefromzero.journal.trade.application.TradeStore;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * An in-memory {@link TradePlanStore} with the owner filter; the Trades are read from {@code trades}, and a changed
 * Setup is kept here (the real store writes it on the Trade's row).
 */
public class FakeTradePlanStore implements TradePlanStore {

    public final Map<UUID, TradePlan> rows = new LinkedHashMap<>();
    public final Map<UUID, Optional<UUID>> changedSetups = new HashMap<>();
    private final TradeStore trades;

    public FakeTradePlanStore(TradeStore trades) {
        this.trades = trades;
    }

    @Override
    public Optional<PlannedTrade> findTrade(UUID userId, UUID tradeId) {
        return trades.findOwned(userId, tradeId)
                .map(trade -> new PlannedTrade(changedSetups
                        .getOrDefault(tradeId, Optional.ofNullable(trade.terms().setupId()))
                        .orElse(null)));
    }

    @Override
    public Optional<PlannedTrade> lockTrade(UUID userId, UUID tradeId) {
        return findTrade(userId, tradeId);
    }

    @Override
    public void changeSetup(UUID userId, UUID tradeId, UUID setupId, Instant now, String actor) {
        changedSetups.put(tradeId, Optional.ofNullable(setupId));
    }

    @Override
    public Optional<TradePlan> find(UUID userId, UUID tradeId) {
        return Optional.ofNullable(rows.get(tradeId))
                .filter(plan -> plan.userId().equals(userId));
    }

    @Override
    public void save(TradePlan plan) {
        var stored = rows.get(plan.tradeId());
        rows.put(
                plan.tradeId(),
                stored == null
                        ? plan
                        : new TradePlan(
                                plan.tradeId(), plan.userId(), plan.details(), stored.createdAt(), plan.updatedAt()));
    }

    @Override
    public Set<UUID> tradesWithPlan(UUID userId, Collection<UUID> tradeIds) {
        return tradeIds.stream()
                .filter(tradeId -> find(userId, tradeId).isPresent())
                .collect(Collectors.toSet());
    }

    @Override
    public List<TradePlan> findAllOf(UUID userId) {
        return rows.values().stream()
                .filter(plan -> plan.userId().equals(userId))
                .toList();
    }

    @Override
    public int deleteAllOf(UUID userId) {
        var before = rows.size();
        rows.values().removeIf(plan -> plan.userId().equals(userId));
        return before - rows.size();
    }
}
