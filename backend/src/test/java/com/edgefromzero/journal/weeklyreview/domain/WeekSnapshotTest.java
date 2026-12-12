package com.edgefromzero.journal.weeklyreview.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.journal.analytics.domain.ClosedTrade;
import com.edgefromzero.journal.analytics.domain.TradeStatistics;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WeekSnapshotTest {

    private static final Instant MONDAY = Instant.parse("2026-12-07T09:00:00Z");
    private static final UUID INSTRUMENT = UUID.randomUUID();

    private final List<ClosedTrade> closed = new ArrayList<>();
    private final List<WeekSnapshot.WeekTrade> week = new ArrayList<>();

    private UUID trade(String r, String net, ClosedTrade.TradeMistake... mistakes) {
        var id = UUID.randomUUID();
        var at = MONDAY.plusSeconds(closed.size() * 3600L);
        var rMultiple = r == null ? null : new BigDecimal(r);
        closed.add(new ClosedTrade(
                id,
                at,
                at.plusSeconds(600),
                new BigDecimal(net),
                rMultiple,
                "USD",
                null,
                null,
                INSTRUMENT,
                "XAUUSD",
                List.of(mistakes)));
        week.add(new WeekSnapshot.WeekTrade(id, rMultiple, new BigDecimal(net)));
        return id;
    }

    private WeekSnapshot snapshot() {
        return WeekSnapshot.of(TradeStatistics.of(closed, ZoneOffset.UTC), week);
    }

    private static ClosedTrade.TradeMistake mistake(UUID id, String name, String costR) {
        return new ClosedTrade.TradeMistake(id, name, "EXECUTION", costR == null ? null : new BigDecimal(costR));
    }

    @Test
    void of_tradesWithR_bestAndWorstByR_figuresFromTheStatistics() {
        var small = trade("0.5000", "50");
        var big = trade("2.0000", "100"); // the best by R, though another Trade made more money
        var loss = trade("-1.0000", "-50");
        trade(null, "300"); // no R: not a candidate while others have one

        var snapshot = snapshot();

        assertThat(snapshot.bestTradeId()).isEqualTo(big);
        assertThat(snapshot.worstTradeId()).isEqualTo(loss);
        assertThat(small).isNotIn(snapshot.bestTradeId(), snapshot.worstTradeId());
        var figures = snapshot.figures();
        assertThat(figures.tradeCount()).isEqualTo(4);
        assertThat(figures.wins()).isEqualTo(3);
        assertThat(figures.losses()).isEqualTo(1);
        assertThat(figures.netResult()).isEqualTo("400.0000");
        assertThat(figures.currency()).isEqualTo("USD");
        assertThat(figures.totalR()).isEqualTo("1.5000");
        assertThat(figures.tradesWithoutR()).isEqualTo(1);
        assertThat(figures.winRate()).isEqualTo("0.7500");
    }

    @Test
    void of_noTradeWithR_bestAndWorstByNet() {
        var middle = trade(null, "10");
        var best = trade(null, "80");
        var worst = trade(null, "-30");

        var snapshot = snapshot();

        assertThat(snapshot.bestTradeId()).isEqualTo(best);
        assertThat(snapshot.worstTradeId()).isEqualTo(worst);
        assertThat(middle).isNotIn(snapshot.bestTradeId(), snapshot.worstTradeId());
        assertThat(snapshot.figures().totalR()).isNull();
    }

    @Test
    void of_sameR_tieBrokenByNet() {
        var lower = trade("1.0000", "10");
        var higher = trade("1.0000", "20");

        var snapshot = snapshot();

        assertThat(snapshot.bestTradeId()).isEqualTo(higher);
        assertThat(snapshot.worstTradeId()).isEqualTo(lower);
    }

    @Test
    void of_emptyWeek_hasNoTradesAndZeroFigures() {
        var snapshot = snapshot();

        assertThat(snapshot.bestTradeId()).isNull();
        assertThat(snapshot.worstTradeId()).isNull();
        assertThat(snapshot.topMistakes()).isEmpty();
        assertThat(snapshot.figures().tradeCount()).isZero();
        assertThat(snapshot.figures().netResult()).isNull();
        assertThat(snapshot.figures().winRate()).isNull();
    }

    @Test
    void of_mistakes_topThreeByCountThenCostThenName() {
        var late = UUID.randomUUID();
        var size = UUID.randomUUID();
        var fomo = UUID.randomUUID();
        var stop = UUID.randomUUID();
        trade("1", "10", mistake(late, "Late entry", "0.2"), mistake(size, "Oversized", "0.5"));
        trade("1", "10", mistake(late, "Late entry", "0.3"), mistake(fomo, "FOMO", "0.1"));
        trade("1", "10", mistake(size, "Oversized", null), mistake(stop, "Moved stop", "0.4"));
        trade("1", "10", mistake(fomo, "FOMO", "0.4"));

        var top = snapshot().topMistakes();

        // Late entry 2 (0.5 R), Oversized 2 (0.5 R), FOMO 2 (0.5 R): equal count and cost, by name; Moved stop drops.
        assertThat(top).extracting(WeekSnapshot.TopMistake::name).containsExactly("FOMO", "Late entry", "Oversized");
        assertThat(top.getFirst().count()).isEqualTo(2);
        assertThat(top.getFirst().totalCostR()).isEqualTo("0.5000");
    }

    @Test
    void of_mistakeCosts_largerTotalCostRanksFirstAtEqualCount() {
        var cheap = UUID.randomUUID();
        var dear = UUID.randomUUID();
        trade("1", "10", mistake(cheap, "A cheap one", "0.1"), mistake(dear, "Z dear one", "0.9"));

        assertThat(snapshot().topMistakes())
                .extracting(WeekSnapshot.TopMistake::name)
                .containsExactly("Z dear one", "A cheap one");
    }

    @Test
    void constructor_moreThanThreeTopMistakes_isRefused() {
        var figures = snapshot().figures();
        var four = List.of(
                new WeekSnapshot.TopMistake(UUID.randomUUID(), "a", 1, null),
                new WeekSnapshot.TopMistake(UUID.randomUUID(), "b", 1, null),
                new WeekSnapshot.TopMistake(UUID.randomUUID(), "c", 1, null),
                new WeekSnapshot.TopMistake(UUID.randomUUID(), "d", 1, null));

        assertThatThrownBy(() -> new WeekSnapshot(figures, four, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
