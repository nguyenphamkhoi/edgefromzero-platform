package com.edgefromzero.journal.analytics.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.journal.analytics.AnalyticsFixture;
import com.edgefromzero.journal.analytics.AnalyticsFixture.FixtureTrade;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * JRN-10: {@link TradeStatistics} against the hand-computed fixture of {@link AnalyticsFixture} (its comment table holds
 * every expected figure), a second case with two currencies, a case without losses and an empty list.
 */
class TradeStatisticsTest {

    private static UUID uuid(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    private static BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private static ClosedTrade closed(FixtureTrade trade, String currency) {
        var mistakes = trade.mistakes().stream()
                .map(m -> new ClosedTrade.TradeMistake(uuid(m.name()), m.name(), m.group(), decimal(m.costR())))
                .toList();
        return new ClosedTrade(
                uuid(trade.name()),
                trade.openedAt(),
                trade.closedAt(),
                new BigDecimal(trade.net()),
                decimal(trade.r()),
                currency,
                trade.setup() == null ? null : uuid(trade.setup()),
                trade.setup(),
                uuid(trade.symbol()),
                trade.symbol(),
                mistakes);
    }

    private static List<ClosedTrade> fixture() {
        return AnalyticsFixture.TRADES.stream().map(t -> closed(t, "USD")).toList();
    }

    private static String text(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private static List<String> row(Breakdown b) {
        return Arrays.asList(
                b.label(),
                String.valueOf(b.tradeCount()),
                String.valueOf(b.wins()),
                String.valueOf(b.losses()),
                text(b.winRate()),
                text(b.expectancyR()),
                text(b.totalR()),
                text(b.netResult()));
    }

    @Test
    void of_handComputedFixture_matchesEveryTotal() {
        var stats = TradeStatistics.of(fixture(), AnalyticsFixture.ZONE);

        assertThat(stats.tradeCount()).isEqualTo(12);
        assertThat(stats.wins()).isEqualTo(6);
        assertThat(stats.losses()).isEqualTo(5);
        assertThat(stats.breakevens()).isEqualTo(1);
        assertThat(text(stats.winRate())).isEqualTo("0.5455");
        assertThat(text(stats.avgWinR())).isEqualTo("1.4500");
        assertThat(text(stats.avgLossR())).isEqualTo("-0.7500");
        assertThat(text(stats.expectancyR())).isEqualTo("0.3182");
        assertThat(text(stats.expectancyMoney())).isEqualTo("41.6667");
        assertThat(text(stats.netResult())).isEqualTo("500.0000");
        assertThat(stats.currency()).isEqualTo("USD");
        assertThat(stats.mixedCurrencies()).isFalse();
        assertThat(text(stats.profitFactor())).isEqualTo("2.3333");
        assertThat(text(stats.maxDrawdownMoney())).isEqualTo("200.0000");
        assertThat(text(stats.maxDrawdownR())).isEqualTo("2.5000");
        assertThat(stats.longestWinStreak()).isEqualTo(2);
        assertThat(stats.longestLossStreak()).isEqualTo(2);
        assertThat(stats.tradesWithoutR()).isEqualTo(1);
    }

    @Test
    void of_handComputedFixture_matchesEveryBreakdown() {
        var stats = TradeStatistics.of(fixture(), AnalyticsFixture.ZONE);

        assertThat(stats.bySetup().stream().map(TradeStatisticsTest::row))
                .containsExactlyElementsOf(AnalyticsFixture.BY_SETUP);
        assertThat(stats.bySetup().get(2).key()).isEqualTo(TradeStatistics.NO_SETUP);
        assertThat(stats.byInstrument().stream().map(TradeStatisticsTest::row))
                .containsExactlyElementsOf(AnalyticsFixture.BY_INSTRUMENT);
        assertThat(stats.byWeekday().stream().map(TradeStatisticsTest::row))
                .containsExactlyElementsOf(AnalyticsFixture.BY_WEEKDAY);
        assertThat(stats.byWeekday().get(0).key()).isEqualTo("MONDAY");
        assertThat(stats.byHour()).hasSize(24);
        for (var hour = 0; hour < 24; hour++) {
            var expected = AnalyticsFixture.BY_HOUR.get(hour);
            var actual = stats.byHour().get(hour);
            assertThat(actual.key()).isEqualTo(String.valueOf(hour));
            if (expected == null) {
                assertThat(row(actual))
                        .containsExactly(String.format("%02d:00", hour), "0", "0", "0", null, null, null, null);
            } else {
                assertThat(row(actual)).as("hour %d", hour).isEqualTo(expected);
            }
        }
        assertThat(stats.byMistake().stream()
                        .map(m -> Arrays.asList(m.name(), m.group(), String.valueOf(m.count()), text(m.totalCostR()))))
                .containsExactlyElementsOf(AnalyticsFixture.BY_MISTAKE);
        assertThat(stats.equityCurveR().stream().map(p -> List.of(p.tradeId().toString(), text(p.cumulativeR()))))
                .containsExactlyElementsOf(AnalyticsFixture.EQUITY_CURVE.stream()
                        .map(p -> List.of(uuid(p.get(0)).toString(), p.get(1)))
                        .toList());
    }

    @Test
    void of_utcZone_movesWeekdaysAndHoursToUtc() {
        var stats = TradeStatistics.of(fixture(), ZoneOffset.UTC);

        // T2 entered Monday 20:30 UTC (Tuesday in +7), T9 Friday 17:30 UTC (Saturday in +7).
        assertThat(stats.byWeekday().get(0).tradeCount()).isEqualTo(4);
        assertThat(stats.byWeekday().get(5).tradeCount()).isZero();
        assertThat(stats.byHour().get(20).tradeCount()).isEqualTo(1);
        assertThat(stats.byHour().get(8).tradeCount()).isZero();
    }

    @Test
    void of_twoCurrencies_leavesMoneyOutAndKeepsR() {
        var trades = new ArrayList<>(List.of(
                closed(AnalyticsFixture.TRADES.get(0), "USD"),
                closed(AnalyticsFixture.TRADES.get(1), "EUR"),
                closed(AnalyticsFixture.TRADES.get(2), "USD")));

        var stats = TradeStatistics.of(trades, ZoneOffset.UTC);

        // +1 R, −0.5 R, +2 R: expectancy 2.5/3 = 0.8333, cumulative 1, .5, 2.5 → drawdown 0.5.
        assertThat(stats.mixedCurrencies()).isTrue();
        assertThat(stats.currency()).isNull();
        assertThat(stats.netResult()).isNull();
        assertThat(stats.expectancyMoney()).isNull();
        assertThat(stats.profitFactor()).isNull();
        assertThat(stats.maxDrawdownMoney()).isNull();
        assertThat(stats.bySetup())
                .allSatisfy(row -> assertThat(row.netResult()).isNull());
        assertThat(text(stats.winRate())).isEqualTo("0.6667");
        assertThat(text(stats.expectancyR())).isEqualTo("0.8333");
        assertThat(text(stats.maxDrawdownR())).isEqualTo("0.5000");
    }

    @Test
    void of_onlyWinsAndBreakevens_hasNoProfitFactorOrLossFigures() {
        var trades =
                List.of(closed(AnalyticsFixture.TRADES.get(0), "USD"), closed(AnalyticsFixture.TRADES.get(6), "USD"));

        var stats = TradeStatistics.of(trades, ZoneOffset.UTC);

        assertThat(stats.profitFactor()).isNull();
        assertThat(stats.avgLossR()).isNull();
        assertThat(text(stats.winRate())).isEqualTo("1.0000");
        assertThat(text(stats.maxDrawdownMoney())).isEqualTo("0.0000");
        assertThat(stats.longestLossStreak()).isZero();
    }

    @Test
    void of_noTrades_answersZerosNullsAndEmptyRows() {
        var stats = TradeStatistics.of(List.of(), ZoneOffset.UTC);

        assertThat(stats.tradeCount()).isZero();
        assertThat(stats.winRate()).isNull();
        assertThat(stats.expectancyR()).isNull();
        assertThat(stats.expectancyMoney()).isNull();
        assertThat(stats.netResult()).isNull();
        assertThat(stats.currency()).isNull();
        assertThat(stats.mixedCurrencies()).isFalse();
        assertThat(stats.maxDrawdownR()).isNull();
        assertThat(stats.maxDrawdownMoney()).isNull();
        assertThat(stats.bySetup()).isEmpty();
        assertThat(stats.byMistake()).isEmpty();
        assertThat(stats.byWeekday()).hasSize(7);
        assertThat(stats.byHour()).hasSize(24);
        assertThat(stats.equityCurveR()).isEmpty();
    }

    @Test
    void closedTrade_withoutMistakeList_hasNone() {
        var trade = new ClosedTrade(
                uuid("x"),
                Instant.EPOCH,
                Instant.EPOCH,
                BigDecimal.ONE,
                null,
                "USD",
                null,
                null,
                uuid("i"),
                "XAUUSD",
                null);

        assertThat(trade.mistakes()).isEmpty();
    }
}
