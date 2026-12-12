package com.edgefromzero.journal.weeklyreview.domain;

import com.edgefromzero.journal.analytics.domain.TradeStatistics;
import java.math.BigDecimal;

/**
 * The figures of a Weekly review: JRN-10's summary of the week's Closed trades ({@link TradeStatistics}), frozen at
 * creation or at the last Recompute. Ratios, R and money are decimal strings with 4 decimals, null where undefined (as
 * JRN-10 answers them); money figures are null with {@code mixedCurrencies} true when the accounts differ in currency.
 * {@code totalR} is the sum of the R-multiples of the Trades that have one (null when none has).
 */
public record WeekFigures(
        int tradeCount,
        int wins,
        int losses,
        int breakevens,
        String winRate,
        String avgWinR,
        String avgLossR,
        String expectancyR,
        String expectancyMoney,
        String netResult,
        String currency,
        boolean mixedCurrencies,
        String profitFactor,
        String maxDrawdownR,
        String maxDrawdownMoney,
        int longestWinStreak,
        int longestLossStreak,
        int tradesWithoutR,
        String totalR) {

    public static WeekFigures of(TradeStatistics s) {
        var curve = s.equityCurveR();
        return new WeekFigures(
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
                curve.isEmpty() ? null : text(curve.getLast().cumulativeR()));
    }

    private static String text(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }
}
