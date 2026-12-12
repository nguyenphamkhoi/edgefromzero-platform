package com.edgefromzero.journal.rule.domain;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The rule check of one entry (JRN-13, Phase 3 plan decision 26), against the owner's other entered Trades on every
 * account:
 *
 * <ul>
 *   <li>{@link Rule#AFTER_LOSS}: another Trade with a net result below 0 closed before the entry, less than
 *       {@code minutesAfterLoss} minutes before it (exactly N minutes is no breach);
 *   <li>{@link Rule#MAX_PER_DAY}: more than {@code maxTradesPerDay} entries fall on the entry's calendar day in the
 *       Member's zone up to and including this one; entries are ordered by entry time, then by id (so of two entries at
 *       the same instant the one with the smaller id, the earlier one, comes first).
 * </ul>
 *
 * A limit of 0 turns its rule off. Planned and cancelled Trades are not passed in (they have no entry).
 */
public final class RuleCheck {

    /** One entry to check. */
    public record Entry(UUID tradeId, Instant openedAt) {}

    /**
     * Another entered Trade of the owner: its entry, and its close and net result when it is closed (null while open).
     */
    public record OtherTrade(UUID id, Instant openedAt, Instant closedAt, BigDecimal netResult) {}

    /** A rule the entry broke and the limit it broke. */
    public record Breach(Rule rule, int limit) {}

    /**
     * The other Trades the check needs: those entered in {@code [dayFrom, entry]} and those closed in
     * {@code (lossFrom, entry)}; either window is null when its rule is off.
     */
    public record Window(Instant dayFrom, Instant lossFrom) {}

    private final int minutesAfterLoss;
    private final int maxTradesPerDay;
    private final ZoneId zone;

    public RuleCheck(int minutesAfterLoss, int maxTradesPerDay, ZoneId zone) {
        if (minutesAfterLoss < 0 || maxTradesPerDay < 0) {
            throw new IllegalArgumentException("A rule limit is 0 or more");
        }
        this.minutesAfterLoss = minutesAfterLoss;
        this.maxTradesPerDay = maxTradesPerDay;
        this.zone = zone;
    }

    /** The windows of the other Trades to read for an entry at {@code openedAt}. */
    public Window window(Instant openedAt) {
        return new Window(
                maxTradesPerDay == 0 ? null : dayStart(openedAt),
                minutesAfterLoss == 0 ? null : openedAt.minus(Duration.ofMinutes(minutesAfterLoss)));
    }

    /** The rules {@code entry} broke, {@link Rule#AFTER_LOSS} first; {@code others} may hold more than the windows. */
    public List<Breach> check(Entry entry, List<OtherTrade> others) {
        var breaches = new ArrayList<Breach>();
        if (minutesAfterLoss > 0 && afterLoss(entry, others)) {
            breaches.add(new Breach(Rule.AFTER_LOSS, minutesAfterLoss));
        }
        if (maxTradesPerDay > 0 && pastDailyLimit(entry, others)) {
            breaches.add(new Breach(Rule.MAX_PER_DAY, maxTradesPerDay));
        }
        return List.copyOf(breaches);
    }

    private boolean afterLoss(Entry entry, List<OtherTrade> others) {
        var from = entry.openedAt().minus(Duration.ofMinutes(minutesAfterLoss));
        return others.stream()
                .filter(other -> !other.id().equals(entry.tradeId()))
                .filter(other -> other.closedAt() != null && other.netResult() != null)
                .filter(other -> other.netResult().signum() < 0)
                .anyMatch(other -> other.closedAt().isBefore(entry.openedAt())
                        && other.closedAt().isAfter(from));
    }

    private boolean pastDailyLimit(Entry entry, List<OtherTrade> others) {
        var from = dayStart(entry.openedAt());
        var earlier = others.stream()
                .filter(other -> !other.id().equals(entry.tradeId()))
                .filter(other -> other.openedAt() != null && !other.openedAt().isBefore(from))
                .filter(other -> other.openedAt().isBefore(entry.openedAt())
                        || (other.openedAt().equals(entry.openedAt())
                                && other.id().compareTo(entry.tradeId()) < 0))
                .count();
        return earlier >= maxTradesPerDay;
    }

    private Instant dayStart(Instant instant) {
        return instant.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant();
    }
}
