package com.edgefromzero.journal.rule.application;

import com.edgefromzero.journal.rule.domain.Rule;
import com.edgefromzero.journal.rule.domain.RuleCheck;
import com.edgefromzero.journal.trade.application.TradeFilter;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Persistence of {@code journal.rule_alerts} and of the rule flags on {@code journal.trades}; every statement filters on
 * the owner.
 */
public interface RuleAlertStore {

    /**
     * The owner's entered ({@code OPEN} or {@code CLOSED}) Trades other than {@code tradeId} entered in
     * {@code [window.dayFrom, openedAt]} or closed with a net result below 0 in {@code (window.lossFrom, openedAt)}.
     */
    List<RuleCheck.OtherTrade> othersAround(UUID userId, UUID tradeId, Instant openedAt, RuleCheck.Window window);

    /**
     * Writes the alert and adds the rule's name to the Trade's {@code rule_flags} (once); answers false, writing
     * nothing, when the Trade already has an alert of that rule.
     */
    boolean insert(UUID id, UUID userId, UUID tradeId, Rule rule, int limit, Instant createdAt);

    /** One page of the owner's alerts of the Trades matching {@code filter}, of {@code rule} when set, newest first. */
    List<RuleAlertView> page(UUID userId, TradeFilter filter, Rule rule, int page, int size);

    long count(UUID userId, TradeFilter filter, Rule rule);

    /** One row per rule with at least one alert of a Trade matching {@code filter}. */
    List<RuleAlertSummary> summary(UUID userId, TradeFilter filter);

    /** Every alert of the owner, newest first (data export). */
    List<ExportedRuleAlert> findAllOf(UUID userId);

    /** Deletes every alert of the owner and answers how many. */
    int deleteAllOf(UUID userId);
}
