package com.edgefromzero.journal.trade.application;

import com.edgefromzero.journal.money.domain.Decimals;
import com.edgefromzero.journal.setup.domain.Timeframe;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.Exit;
import com.edgefromzero.journal.trade.domain.PlannedLevels;
import com.edgefromzero.journal.trade.domain.Trade;
import com.edgefromzero.journal.trade.domain.TradeSource;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Trade as its owner reads it: every field, the computed figures in the account's {@code currency} (decimal strings,
 * null until they apply), the plan next to the execution, the Exits by time, the Tags and the {@code version} sent back
 * with a change.
 */
public record TradeView(
        UUID id,
        UUID accountId,
        String accountName,
        String currency,
        UUID instrumentId,
        String symbol,
        @Nullable UUID setupId,
        @Nullable String setupName,
        Direction direction,
        TradeStatus status,
        @Nullable Timeframe timeframe,
        PlannedLevelsView planned,
        @Nullable Instant openedAt,
        @Nullable Instant closedAt,
        @Nullable String entryPrice,
        @Nullable String size,
        @Nullable String initialSl,
        @Nullable String initialTp,
        @Nullable String finalSl,
        @Nullable String finalTp,
        String commission,
        String swap,
        @Nullable String grossResult,
        @Nullable String netResult,
        @Nullable String initialRisk,
        @Nullable String rMultiple,
        @Nullable Long durationSeconds,
        PlanVsExecution planVsExecution,
        List<TradeExitView> exits,
        List<String> tags,
        List<String> ruleFlags,
        TradeSource source,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    /** The plan's prices and size. */
    public record PlannedLevelsView(
            @Nullable String entry,
            @Nullable String sl,
            @Nullable String tp,
            @Nullable String size) {

        static PlannedLevelsView of(PlannedLevels planned) {
            return new PlannedLevelsView(
                    format(planned.entry()), format(planned.sl()), format(planned.tp()), format(planned.size()));
        }
    }

    /** One line of the plan-vs-execution table. */
    public record PlannedActual(
            @Nullable String planned, @Nullable String actual) {}

    /** Planned entry, SL, TP and size against the entry price, the initial SL and TP and the size. */
    public record PlanVsExecution(PlannedActual entry, PlannedActual sl, PlannedActual tp, PlannedActual size) {}

    /** One Exit; {@code resultEntered} when the member or an import gave its result instead of the prices. */
    public record TradeExitView(Instant exitedAt, String price, String size, String result, boolean resultEntered) {

        static TradeExitView of(Exit exit) {
            return new TradeExitView(
                    exit.exitedAt(),
                    Decimals.format(exit.price()),
                    Decimals.format(exit.size()),
                    Decimals.format(exit.result()),
                    exit.resultEntered());
        }
    }

    /** The names a view shows next to the ids, read with the Trade (its account, Instrument and Setup). */
    public record Labels(
            String accountName,
            String currency,
            String symbol,
            @Nullable String setupName) {}

    public static TradeView of(Trade trade, Labels labels) {
        var terms = trade.terms();
        var execution = trade.execution();
        var figures = trade.figures();
        var planned = terms.planned();
        var entryPrice = execution == null ? null : execution.entryPrice();
        var size = execution == null ? null : execution.size();
        var initialSl = execution == null ? null : execution.initialSl();
        var initialTp = execution == null ? null : execution.initialTp();
        return new TradeView(
                trade.id(),
                terms.accountId(),
                labels.accountName(),
                labels.currency(),
                terms.instrumentId(),
                labels.symbol(),
                terms.setupId(),
                labels.setupName(),
                terms.direction(),
                trade.status(),
                terms.timeframe(),
                PlannedLevelsView.of(planned),
                execution == null ? null : execution.openedAt(),
                trade.closedAt(),
                format(entryPrice),
                format(size),
                format(initialSl),
                format(initialTp),
                execution == null ? null : format(execution.finalSl()),
                execution == null ? null : format(execution.finalTp()),
                Decimals.format(terms.commission()),
                Decimals.format(terms.swap()),
                format(figures.grossResult()),
                format(figures.netResult()),
                format(figures.initialRisk()),
                format(figures.rMultiple()),
                trade.durationSeconds(),
                new PlanVsExecution(
                        new PlannedActual(format(planned.entry()), format(entryPrice)),
                        new PlannedActual(format(planned.sl()), format(initialSl)),
                        new PlannedActual(format(planned.tp()), format(initialTp)),
                        new PlannedActual(format(planned.size()), format(size))),
                trade.exits().stream().map(TradeExitView::of).toList(),
                terms.tags(),
                trade.ruleFlags(),
                trade.source(),
                trade.createdAt(),
                trade.updatedAt(),
                trade.version());
    }

    static String format(BigDecimal value) {
        return value == null ? null : Decimals.format(value);
    }
}
