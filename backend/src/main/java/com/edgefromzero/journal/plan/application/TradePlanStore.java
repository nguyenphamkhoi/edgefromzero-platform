package com.edgefromzero.journal.plan.application;

import com.edgefromzero.journal.plan.domain.TradePlan;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Persistence of {@code journal.trade_plans} with its {@code trade_checklist_answers}, and the Plan's view of the Trade
 * it belongs to (its Setup). Every method reads or writes only the rows of the given owner.
 */
public interface TradePlanStore {

    /** The owner's Trade a Plan is written for: its current Setup (null when none). */
    record PlannedTrade(UUID setupId) {}

    /** The owner's Trade; empty when it does not exist or belongs to another member. */
    Optional<PlannedTrade> findTrade(UUID userId, UUID tradeId);

    /** {@link #findTrade}, locking the Trade's row until the transaction ends, so two writes of a Plan run in turn. */
    Optional<PlannedTrade> lockTrade(UUID userId, UUID tradeId);

    /** Sets the Trade's Setup (null clears it) and raises the Trade's version, as an edit of the Trade does. */
    void changeSetup(UUID userId, UUID tradeId, UUID setupId, Instant now, String actor);

    /** The owner's Plan of the Trade with its checklist answers in the order sent; empty when none is written. */
    Optional<TradePlan> find(UUID userId, UUID tradeId);

    /** Writes the Plan and replaces its checklist answers; a stored Plan keeps its {@code created_at}. */
    void save(TradePlan plan);

    /** The ids among the owner's Trades {@code tradeIds} that have a Plan (JRN-03's undo confirmation). */
    Set<UUID> tradesWithPlan(UUID userId, Collection<UUID> tradeIds);

    /** Every Plan of the owner with its answers, for the data export (IDN-12). */
    List<TradePlan> findAllOf(UUID userId);

    /** Deletes every Plan and checklist answer of the owner and answers how many Plans (IDN-13). */
    int deleteAllOf(UUID userId);
}
