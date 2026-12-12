package com.edgefromzero.journal.weeklyreview.api;

import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.weeklyreview.application.TradeLink;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviewView;
import com.edgefromzero.journal.weeklyreview.domain.WeekFigures;
import com.edgefromzero.journal.weeklyreview.domain.WeekSnapshot;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * JRN-11: a Weekly review as its owner reads it. {@code from}/{@code to} are the week's bounds (Monday 00:00 to the next
 * Monday 00:00 in the owner's time zone at creation); {@code figures}, {@code topMistakes} and the best and worst Trade
 * are the snapshot; a best or worst Trade deleted since shows with {@code gone} true and no other detail.
 */
record WeeklyReviewResponse(
        String isoWeek,
        Instant from,
        Instant to,
        WeeklyReviewFigures figures,
        List<WeeklyReviewTopMistake> topMistakes,
        @Nullable WeeklyReviewTrade bestTrade,
        @Nullable WeeklyReviewTrade worstTrade,
        @Nullable String notes,
        @Nullable String focusNextWeek,
        @Nullable Instant completedAt,
        long version) {

    /** JRN-10's summary of the week (decimal strings with 4 decimals, null where undefined). */
    record WeeklyReviewFigures(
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
            @Nullable String totalR) {}

    /** One of the week's most frequent Mistakes and the summed cost in R of its Trades (null when none is estimated). */
    record WeeklyReviewTopMistake(
            UUID mistakeId,
            String name,
            int count,
            @Nullable String totalCostR) {}

    /** The best or worst Trade as it is now; only {@code tradeId} and {@code gone} true once it is deleted. */
    record WeeklyReviewTrade(
            UUID tradeId,
            boolean gone,
            @Nullable String symbol,
            @Nullable Direction direction,
            @Nullable String rMultiple,
            @Nullable String netResult) {}

    static WeeklyReviewResponse of(WeeklyReviewView view) {
        var review = view.review();
        var snapshot = review.snapshot();
        return new WeeklyReviewResponse(
                review.week().toString(),
                review.weekStart(),
                review.weekEnd(),
                figures(snapshot.figures()),
                snapshot.topMistakes().stream()
                        .map(WeeklyReviewResponse::mistake)
                        .toList(),
                trade(snapshot.bestTradeId(), view.links()),
                trade(snapshot.worstTradeId(), view.links()),
                review.notes().notes(),
                review.notes().focusNextWeek(),
                review.completedAt(),
                review.version());
    }

    private static WeeklyReviewFigures figures(WeekFigures f) {
        return new WeeklyReviewFigures(
                f.tradeCount(),
                f.wins(),
                f.losses(),
                f.breakevens(),
                f.winRate(),
                f.avgWinR(),
                f.avgLossR(),
                f.expectancyR(),
                f.expectancyMoney(),
                f.netResult(),
                f.currency(),
                f.mixedCurrencies(),
                f.profitFactor(),
                f.maxDrawdownR(),
                f.maxDrawdownMoney(),
                f.longestWinStreak(),
                f.longestLossStreak(),
                f.tradesWithoutR(),
                f.totalR());
    }

    private static WeeklyReviewTopMistake mistake(WeekSnapshot.TopMistake m) {
        return new WeeklyReviewTopMistake(m.mistakeId(), m.name(), m.count(), m.totalCostR());
    }

    private static WeeklyReviewTrade trade(UUID id, Map<UUID, TradeLink> links) {
        if (id == null) {
            return null;
        }
        var link = links.get(id);
        if (link == null) {
            return new WeeklyReviewTrade(id, true, null, null, null, null);
        }
        return new WeeklyReviewTrade(
                id, false, link.symbol(), link.direction(), text(link.rMultiple()), text(link.netResult()));
    }

    private static String text(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }
}
