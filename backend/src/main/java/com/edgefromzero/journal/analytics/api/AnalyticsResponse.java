package com.edgefromzero.journal.analytics.api;

import com.edgefromzero.journal.analytics.domain.Breakdown;
import com.edgefromzero.journal.analytics.domain.EquityPoint;
import com.edgefromzero.journal.analytics.domain.MistakeBreakdown;
import com.edgefromzero.journal.analytics.domain.TradeStatistics;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * JRN-10: the Analytics of the filter's Closed trades. Ratios, R and money are decimal strings with 4 decimals, null
 * where undefined; money figures are null with {@code mixedCurrencies} true when the Trades' accounts differ in currency.
 */
record AnalyticsResponse(
        int tradeCount,
        int wins,
        int losses,
        int breakevens,
        @Nullable String winRate,
        @Nullable String avgWinR,
        @Nullable String avgLossR,
        @Nullable String expectancyR,
        @Nullable String expectancyMoney,
        @Nullable String netResult,
        @Nullable String currency,
        boolean mixedCurrencies,
        @Nullable String profitFactor,
        @Nullable String maxDrawdownR,
        @Nullable String maxDrawdownMoney,
        int longestWinStreak,
        int longestLossStreak,
        int tradesWithoutR,
        List<BreakdownRow> bySetup,
        List<MistakeRow> byMistake,
        List<BreakdownRow> byInstrument,
        List<BreakdownRow> byWeekday,
        List<BreakdownRow> byHour,
        List<EquityPointRow> equityCurveR) {

    /** One row of a breakdown (Setup, Instrument, weekday {@code MONDAY}…, hour {@code 0}–{@code 23}). */
    record BreakdownRow(
            String key,
            String label,
            int tradeCount,
            int wins,
            int losses,
            @Nullable String winRate,
            @Nullable String expectancyR,
            @Nullable String totalR,
            @Nullable String netResult) {}

    /** One Mistake: the Trades that carry it and their summed estimated cost in R (null when none is estimated). */
    record MistakeRow(
            UUID mistakeId,
            String name,
            String group,
            int count,
            @Nullable String totalCostR) {}

    /** The cumulative R after one Closed trade. */
    record EquityPointRow(UUID tradeId, Instant closedAt, String cumulativeR) {}

    static AnalyticsResponse of(TradeStatistics s) {
        return new AnalyticsResponse(
                s.tradeCount(),
                s.wins(),
                s.losses(),
                s.breakevens(),
                text(s.winRate()),
                text(s.avgWinR()),
                text(s.avgLossR()),
                text(s.expectancyR()),
                text(s.expectancyMoney()),
                text(s.netResult()),
                s.currency(),
                s.mixedCurrencies(),
                text(s.profitFactor()),
                text(s.maxDrawdownR()),
                text(s.maxDrawdownMoney()),
                s.longestWinStreak(),
                s.longestLossStreak(),
                s.tradesWithoutR(),
                rows(s.bySetup()),
                s.byMistake().stream().map(AnalyticsResponse::mistake).toList(),
                rows(s.byInstrument()),
                rows(s.byWeekday()),
                rows(s.byHour()),
                s.equityCurveR().stream().map(AnalyticsResponse::point).toList());
    }

    private static List<BreakdownRow> rows(List<Breakdown> breakdowns) {
        return breakdowns.stream()
                .map(b -> new BreakdownRow(
                        b.key(),
                        b.label(),
                        b.tradeCount(),
                        b.wins(),
                        b.losses(),
                        text(b.winRate()),
                        text(b.expectancyR()),
                        text(b.totalR()),
                        text(b.netResult())))
                .toList();
    }

    private static MistakeRow mistake(MistakeBreakdown m) {
        return new MistakeRow(m.mistakeId(), m.name(), m.group(), m.count(), text(m.totalCostR()));
    }

    private static EquityPointRow point(EquityPoint p) {
        return new EquityPointRow(p.tradeId(), p.closedAt(), text(p.cumulativeR()));
    }

    private static String text(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }
}
