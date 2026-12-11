package com.edgefromzero.journal.trade.application;

import com.edgefromzero.journal.money.domain.Decimals;
import com.edgefromzero.journal.setup.domain.Timeframe;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.Trade;
import com.edgefromzero.journal.trade.domain.TradeSource;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A Trade in the owner's data export ({@code journal.json}, decision 32): every stored field with its Exits and Tags;
 * the account, Instrument and Setup by id (they are exported beside it).
 */
public record ExportedTrade(
        UUID id,
        UUID accountId,
        UUID instrumentId,
        UUID setupId,
        Direction direction,
        TradeStatus status,
        Timeframe timeframe,
        TradeView.PlannedLevelsView planned,
        Instant openedAt,
        Instant closedAt,
        String entryPrice,
        String size,
        String initialSl,
        String initialTp,
        String finalSl,
        String finalTp,
        String commission,
        String swap,
        String grossResult,
        String netResult,
        String initialRisk,
        String rMultiple,
        List<String> ruleFlags,
        TradeSource source,
        String externalPositionId,
        List<TradeView.TradeExitView> exits,
        List<String> tags,
        Instant createdAt,
        Instant updatedAt) {

    public static ExportedTrade of(Trade trade) {
        var terms = trade.terms();
        var execution = trade.execution();
        var figures = trade.figures();
        return new ExportedTrade(
                trade.id(),
                terms.accountId(),
                terms.instrumentId(),
                terms.setupId(),
                terms.direction(),
                trade.status(),
                terms.timeframe(),
                TradeView.PlannedLevelsView.of(terms.planned()),
                execution == null ? null : execution.openedAt(),
                trade.closedAt(),
                execution == null ? null : TradeView.format(execution.entryPrice()),
                execution == null ? null : TradeView.format(execution.size()),
                execution == null ? null : TradeView.format(execution.initialSl()),
                execution == null ? null : TradeView.format(execution.initialTp()),
                execution == null ? null : TradeView.format(execution.finalSl()),
                execution == null ? null : TradeView.format(execution.finalTp()),
                Decimals.format(terms.commission()),
                Decimals.format(terms.swap()),
                TradeView.format(figures.grossResult()),
                TradeView.format(figures.netResult()),
                TradeView.format(figures.initialRisk()),
                TradeView.format(figures.rMultiple()),
                trade.ruleFlags(),
                trade.source(),
                trade.externalPositionId(),
                trade.exits().stream().map(TradeView.TradeExitView::of).toList(),
                terms.tags(),
                trade.createdAt(),
                trade.updatedAt());
    }
}
