package com.edgefromzero.journal.analytics;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * The hand-computed Analytics fixture of JRN-10, shared by {@code TradeStatisticsTest} (the domain class) and {@code
 * AnalyticsIT} (the same Trades entered through the API): twelve Closed trades of one USD account, entered in the week
 * of Monday 2026-11-02 and read in {@link #ZONE} (UTC+7), each closed one hour after its entry, in this order.
 *
 * <pre>
 * #   entry (UTC)        local (+7)     net    R      setup     instrument mistakes (cost R)       result
 * T1  11-02 01:00        Mon 08:00     +100   1.00   Breakout  XAUUSD                             W
 * T2  11-02 20:30        Tue 03:30      -50  -0.50   Breakout  XAUUSD                             L
 * T3  11-03 02:00        Tue 09:00     +200   2.00   Pullback  EURUSD                             W
 * T4  11-04 02:15        Wed 09:15     -100  -1.00   —         XAUUSD     Moved stop (0.5)        L
 * T5  11-04 07:00        Wed 14:00     -100  -1.00   Breakout  XAUUSD     Moved stop (1), FOMO (—) L
 * T6  11-05 01:00        Thu 08:00     +150   —      —         EURUSD     (no initial SL)          W
 * T7  11-05 13:00        Thu 20:00        0   0.00   Pullback  EURUSD                             B
 * T8  11-06 02:00        Fri 09:00      +50   0.50   Breakout  XAUUSD     (two partial exits)      W
 * T9  11-06 17:30        Sat 00:30     -100  -1.00   Pullback  XAUUSD     FOMO (0.25)             L
 * T10 11-09 01:30        Mon 08:30     +300   3.00   Breakout  EURUSD     (two partial exits)      W
 * T11 11-09 02:00        Mon 09:00      -25  -0.25   —         XAUUSD     Oversized (—)           L
 * T12 11-10 02:45        Tue 09:45      +75   0.75   Pullback  XAUUSD                             W
 *
 * Totals: 12 trades, 6 wins, 5 losses, 1 breakeven; win rate 6/11 = 0.5455.
 * R over the 11 Trades with R (1 without): Σ = 3.5; expectancy 3.5/11 = 0.3182.
 * Average win R (T1 T3 T8 T10 T12) 7.25/5 = 1.4500; average loss R (T2 T4 T5 T9 T11) −3.75/5 = −0.7500.
 * Net Σ = 875 − 375 = 500.0000; expectancy money 500/12 = 41.6667; profit factor 875/375 = 2.3333.
 * Cumulative net: 100 50 250 150 50 200 200 250 150 450 425 500 → max drawdown 250 − 50 = 200.0000.
 * Cumulative R (T6 skipped): 1 .5 2.5 1.5 .5 .5 1 0 3 2.75 3.5 → max drawdown 2.5 − 0 = 2.5000.
 * Streaks: W L W L L W B W L W L W → longest win 2 (T6, T8: the breakeven breaks neither), longest loss 2 (T4 T5).
 *
 * By setup:      Breakout 5 trades 3/2 0.6000 exp 0.6000 ΣR 3.0000 net 300; Pullback 4 trades 2/1 0.6667
 *                exp 0.4375 ΣR 1.7500 net 175; No setup 3 trades 1/2 0.3333 exp −0.6250 ΣR −1.2500 net 25.
 * By instrument: XAUUSD 8 trades 3/5 0.3750 exp −0.1875 ΣR −1.5000 net −150;
 *                EURUSD 4 trades 3/0 1.0000 exp 1.6667 ΣR 5.0000 net 650.
 * By mistake:    Moved stop (EXECUTION) 2 trades ΣcostR 1.5000; FOMO entry (PSYCHOLOGY) 2, 0.2500;
 *                Oversized (RISK) 1, null.
 * By weekday:    Mon 3 (2/1 0.6667 exp 1.2500 ΣR 3.7500 net 375), Tue 3 (2/1 0.6667 0.7500 2.2500 225),
 *                Wed 2 (0/2 0.0000 −1.0000 −2.0000 −200), Thu 2 (1/0 1.0000 0.0000 0.0000 150),
 *                Fri 1 (1/0 1.0000 0.5000 0.5000 50), Sat 1 (0/1 0.0000 −1.0000 −1.0000 −100), Sun 0 (all null).
 * By hour:       00 1 (T9), 03 1 (T2), 08 3 (T1 T6 T10: 3/0 1.0000 exp 2.0000 ΣR 4.0000 net 550),
 *                09 5 (T3 T4 T8 T11 T12: 3/2 0.6000 exp 0.4000 ΣR 2.0000 net 200), 14 1 (T5), 20 1 (T7), others 0.
 * </pre>
 */
public final class AnalyticsFixture {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    /** One Mistake on a fixture Trade; {@code costR} null when not estimated. */
    public record FixtureMistake(String name, String group, String costR) {}

    /** One fixture Trade: net in USD, R null without an initial SL, Setup null without one. */
    public record FixtureTrade(
            String name,
            Instant openedAt,
            String net,
            String r,
            String setup,
            String symbol,
            boolean partialExits,
            List<FixtureMistake> mistakes) {

        public Instant closedAt() {
            return openedAt.plus(Duration.ofHours(1));
        }
    }

    public static final FixtureMistake MOVED_STOP_HALF = new FixtureMistake("Moved stop", "EXECUTION", "0.5");
    public static final FixtureMistake MOVED_STOP_ONE = new FixtureMistake("Moved stop", "EXECUTION", "1");
    public static final FixtureMistake FOMO_UNESTIMATED = new FixtureMistake("FOMO entry", "PSYCHOLOGY", null);
    public static final FixtureMistake FOMO_QUARTER = new FixtureMistake("FOMO entry", "PSYCHOLOGY", "0.25");
    public static final FixtureMistake OVERSIZED = new FixtureMistake("Oversized", "RISK", null);

    public static final List<FixtureTrade> TRADES = List.of(
            trade("T1", "2026-11-02T01:00:00Z", "100", "1", "Breakout", "XAUUSD", false),
            trade("T2", "2026-11-02T20:30:00Z", "-50", "-0.5", "Breakout", "XAUUSD", false),
            trade("T3", "2026-11-03T02:00:00Z", "200", "2", "Pullback", "EURUSD", false),
            trade("T4", "2026-11-04T02:15:00Z", "-100", "-1", null, "XAUUSD", false, MOVED_STOP_HALF),
            trade(
                    "T5",
                    "2026-11-04T07:00:00Z",
                    "-100",
                    "-1",
                    "Breakout",
                    "XAUUSD",
                    false,
                    MOVED_STOP_ONE,
                    FOMO_UNESTIMATED),
            trade("T6", "2026-11-05T01:00:00Z", "150", null, null, "EURUSD", false),
            trade("T7", "2026-11-05T13:00:00Z", "0", "0", "Pullback", "EURUSD", false),
            trade("T8", "2026-11-06T02:00:00Z", "50", "0.5", "Breakout", "XAUUSD", true),
            trade("T9", "2026-11-06T17:30:00Z", "-100", "-1", "Pullback", "XAUUSD", false, FOMO_QUARTER),
            trade("T10", "2026-11-09T01:30:00Z", "300", "3", "Breakout", "EURUSD", true),
            trade("T11", "2026-11-09T02:00:00Z", "-25", "-0.25", null, "XAUUSD", false, OVERSIZED),
            trade("T12", "2026-11-10T02:45:00Z", "75", "0.75", "Pullback", "XAUUSD", false));

    /** Expected weekday rows Monday first: trade count, wins, losses, win rate, expectancy R, total R, net. */
    public static final List<List<String>> BY_WEEKDAY = List.of(
            List.of("Monday", "3", "2", "1", "0.6667", "1.2500", "3.7500", "375.0000"),
            List.of("Tuesday", "3", "2", "1", "0.6667", "0.7500", "2.2500", "225.0000"),
            List.of("Wednesday", "2", "0", "2", "0.0000", "-1.0000", "-2.0000", "-200.0000"),
            List.of("Thursday", "2", "1", "0", "1.0000", "0.0000", "0.0000", "150.0000"),
            List.of("Friday", "1", "1", "0", "1.0000", "0.5000", "0.5000", "50.0000"),
            List.of("Saturday", "1", "0", "1", "0.0000", "-1.0000", "-1.0000", "-100.0000"),
            Arrays.asList("Sunday", "0", "0", "0", null, null, null, null));

    /** Expected setup rows, largest first, in the same columns. */
    public static final List<List<String>> BY_SETUP = List.of(
            List.of("Breakout", "5", "3", "2", "0.6000", "0.6000", "3.0000", "300.0000"),
            List.of("Pullback", "4", "2", "1", "0.6667", "0.4375", "1.7500", "175.0000"),
            List.of("No setup", "3", "1", "2", "0.3333", "-0.6250", "-1.2500", "25.0000"));

    /** Expected instrument rows, largest first, in the same columns. */
    public static final List<List<String>> BY_INSTRUMENT = List.of(
            List.of("XAUUSD", "8", "3", "5", "0.3750", "-0.1875", "-1.5000", "-150.0000"),
            List.of("EURUSD", "4", "3", "0", "1.0000", "1.6667", "5.0000", "650.0000"));

    /** Expected hour rows that hold Trades (every other hour has none). */
    public static final Map<Integer, List<String>> BY_HOUR = Map.of(
            0, List.of("00:00", "1", "0", "1", "0.0000", "-1.0000", "-1.0000", "-100.0000"),
            3, List.of("03:00", "1", "0", "1", "0.0000", "-0.5000", "-0.5000", "-50.0000"),
            8, List.of("08:00", "3", "3", "0", "1.0000", "2.0000", "4.0000", "550.0000"),
            9, List.of("09:00", "5", "3", "2", "0.6000", "0.4000", "2.0000", "200.0000"),
            14, List.of("14:00", "1", "0", "1", "0.0000", "-1.0000", "-1.0000", "-100.0000"),
            20, Arrays.asList("20:00", "1", "0", "0", null, "0.0000", "0.0000", "0.0000"));

    /** Expected Mistake rows, most frequent first: name, group, count, total cost R. */
    public static final List<List<String>> BY_MISTAKE = List.of(
            List.of("Moved stop", "EXECUTION", "2", "1.5000"),
            List.of("FOMO entry", "PSYCHOLOGY", "2", "0.2500"),
            Arrays.asList("Oversized", "RISK", "1", null));

    /** Expected Equity curve: the Trade with an R-multiple and the cumulative R after it. */
    public static final List<List<String>> EQUITY_CURVE = List.of(
            List.of("T1", "1.0000"),
            List.of("T2", "0.5000"),
            List.of("T3", "2.5000"),
            List.of("T4", "1.5000"),
            List.of("T5", "0.5000"),
            List.of("T7", "0.5000"),
            List.of("T8", "1.0000"),
            List.of("T9", "0.0000"),
            List.of("T10", "3.0000"),
            List.of("T11", "2.7500"),
            List.of("T12", "3.5000"));

    private AnalyticsFixture() {}

    private static FixtureTrade trade(
            String name,
            String openedAt,
            String net,
            String r,
            String setup,
            String symbol,
            boolean partialExits,
            FixtureMistake... mistakes) {
        return new FixtureTrade(name, Instant.parse(openedAt), net, r, setup, symbol, partialExits, List.of(mistakes));
    }
}
