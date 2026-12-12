package com.edgefromzero.journal.weeklyreview.domain;

import com.edgefromzero.journal.analytics.domain.TradeStatistics;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * What a Weekly review freezes of its week (JRN-11): the {@link WeekFigures}, the top {@value #TOP_MISTAKES} Mistakes
 * (most Trades first, ties by the larger total cost in R, then by name) and the best and worst Trade: by R-multiple
 * among the Trades that have one, or by net result when no Trade of the week has an R-multiple (ties by net result,
 * then id). Both are null in a week without a Closed trade, and the same Trade when the week has one.
 */
public record WeekSnapshot(WeekFigures figures, List<TopMistake> topMistakes, UUID bestTradeId, UUID worstTradeId) {

    public static final int TOP_MISTAKES = 3;

    /** One of the week's most frequent Mistakes: the Trades that carry it and their summed cost in R (or null). */
    public record TopMistake(UUID mistakeId, String name, int count, String totalCostR) {

        public TopMistake {
            Objects.requireNonNull(mistakeId, "mistakeId");
            Objects.requireNonNull(name, "name");
        }
    }

    /** One Closed trade of the week as the best/worst choice reads it; {@code rMultiple} null without an initial SL. */
    public record WeekTrade(UUID id, BigDecimal rMultiple, BigDecimal netResult) {

        public WeekTrade {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(netResult, "netResult");
        }
    }

    private static final Comparator<WeekTrade> BY_NET =
            Comparator.comparing(WeekTrade::netResult).thenComparing(WeekTrade::id);

    public WeekSnapshot {
        Objects.requireNonNull(figures, "figures");
        topMistakes = List.copyOf(topMistakes);
        if (topMistakes.size() > TOP_MISTAKES) {
            throw new IllegalArgumentException("At most " + TOP_MISTAKES + " top mistakes");
        }
    }

    /** The snapshot of a week from JRN-10's statistics of its Closed trades and the same Trades' R and net result. */
    public static WeekSnapshot of(TradeStatistics statistics, List<WeekTrade> trades) {
        var top = statistics.byMistake().stream() // already most frequent first, ties by cost, then name (JRN-10)
                .limit(TOP_MISTAKES)
                .map(m -> new TopMistake(
                        m.mistakeId(),
                        m.name(),
                        m.count(),
                        m.totalCostR() == null ? null : m.totalCostR().toPlainString()))
                .toList();
        var withR = trades.stream().filter(t -> t.rMultiple() != null).toList();
        var order = withR.isEmpty()
                ? BY_NET
                : Comparator.comparing(WeekTrade::rMultiple).thenComparing(BY_NET);
        var candidates = withR.isEmpty() ? trades : withR;
        var best = candidates.stream().max(order).map(WeekTrade::id).orElse(null);
        var worst = candidates.stream().min(order).map(WeekTrade::id).orElse(null);
        return new WeekSnapshot(WeekFigures.of(statistics), top, best, worst);
    }
}
