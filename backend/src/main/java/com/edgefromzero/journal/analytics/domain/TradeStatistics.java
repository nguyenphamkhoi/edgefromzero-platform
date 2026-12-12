package com.edgefromzero.journal.analytics.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The Analytics of a list of Closed trades (JRN-10, Phase 3 plan decision 23), computed exactly in {@link BigDecimal}
 * and rounded to {@value #SCALE} decimals {@code HALF_UP} at the end only:
 *
 * <ul>
 *   <li>a win has a net result above 0, a loss below 0, a breakeven neither; the win rate is wins / (wins + losses),
 *       null without either;
 *   <li>the average win and loss in R and the Expectancy in R are over the Trades with an R-multiple ({@code
 *       tradesWithoutR} counts the others); the Expectancy in money is the mean net result;
 *   <li>the Profit factor is Σ winning net / |Σ losing net|, null without a loss;
 *   <li>the Drawdowns are the largest fall from a running peak (starting at 0) of the cumulative net result and,
 *       separately, of the cumulative R, in closing order;
 *   <li>the streaks count consecutive wins or losses; a breakeven breaks neither;
 *   <li>money figures (net result, Expectancy in money, Profit factor, Drawdown in money, a breakdown row's net result)
 *       only when every Trade's account has the same currency, else null and {@code mixedCurrencies} true;
 *   <li>breakdowns by Setup (no Setup is its own row, key {@value #NO_SETUP}), Mistake, Instrument, weekday (Monday
 *       first) and hour (0–23) of the entry time in the Member's time zone;
 *   <li>the Equity curve has one point per Trade with an R-multiple.
 * </ul>
 *
 * <p>The input is in closing order ({@code closed_at}, then id), as the projection delivers it.
 */
public record TradeStatistics(
        int tradeCount,
        int wins,
        int losses,
        int breakevens,
        BigDecimal winRate,
        BigDecimal avgWinR,
        BigDecimal avgLossR,
        BigDecimal expectancyR,
        BigDecimal expectancyMoney,
        BigDecimal netResult,
        String currency,
        boolean mixedCurrencies,
        BigDecimal profitFactor,
        BigDecimal maxDrawdownR,
        BigDecimal maxDrawdownMoney,
        int longestWinStreak,
        int longestLossStreak,
        int tradesWithoutR,
        List<Breakdown> bySetup,
        List<MistakeBreakdown> byMistake,
        List<Breakdown> byInstrument,
        List<Breakdown> byWeekday,
        List<Breakdown> byHour,
        List<EquityPoint> equityCurveR) {

    public static final int SCALE = 4;

    /** The key of the breakdown row of the Trades without a Setup. */
    public static final String NO_SETUP = "none";

    public static final String NO_SETUP_LABEL = "No setup";

    private static final Comparator<Breakdown> LARGEST_FIRST = Comparator.comparingInt(Breakdown::tradeCount)
            .reversed()
            .thenComparing(Breakdown::label, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Breakdown::key);

    private static final Comparator<MistakeBreakdown> MOST_FREQUENT_FIRST = Comparator.comparingInt(
                    MistakeBreakdown::count)
            .reversed()
            .thenComparing(MistakeBreakdown::totalCostR, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(MistakeBreakdown::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(MistakeBreakdown::mistakeId);

    public TradeStatistics {
        bySetup = List.copyOf(bySetup);
        byMistake = List.copyOf(byMistake);
        byInstrument = List.copyOf(byInstrument);
        byWeekday = List.copyOf(byWeekday);
        byHour = List.copyOf(byHour);
        equityCurveR = List.copyOf(equityCurveR);
    }

    /** The Analytics of {@code trades} (in closing order), weekdays and hours in {@code zone}. */
    public static TradeStatistics of(List<ClosedTrade> trades, ZoneId zone) {
        Objects.requireNonNull(zone, "zone");
        var currencies = new TreeSet<String>();
        trades.forEach(trade -> currencies.add(trade.currency()));
        var mixed = currencies.size() > 1;
        var money = !trades.isEmpty() && !mixed;

        var all = new Tally();
        var winR = new Tally();
        var lossR = new Tally();
        var winningNet = BigDecimal.ZERO;
        var losingNet = BigDecimal.ZERO;
        var curve = new Curve();
        var curveR = new Curve();
        var equity = new ArrayList<EquityPoint>();
        var winRun = 0;
        var lossRun = 0;
        var longestWin = 0;
        var longestLoss = 0;
        var setups = new LinkedHashMap<String, Tally>();
        var instruments = new LinkedHashMap<String, Tally>();
        var weekdays = tallies(7);
        var hours = tallies(24);
        var mistakes = new LinkedHashMap<UUID, MistakeTally>();

        for (var trade : trades) {
            all.add(trade);
            var r = trade.rMultiple();
            var sign = trade.netResult().signum();
            if (sign > 0) {
                winningNet = winningNet.add(trade.netResult());
                winR.add(trade);
                winRun++;
                lossRun = 0;
                longestWin = Math.max(longestWin, winRun);
            } else if (sign < 0) {
                losingNet = losingNet.add(trade.netResult());
                lossR.add(trade);
                lossRun++;
                winRun = 0;
                longestLoss = Math.max(longestLoss, lossRun);
            }
            curve.add(trade.netResult());
            if (r != null) {
                curveR.add(r);
                equity.add(new EquityPoint(trade.id(), trade.closedAt(), round(curveR.cumulative)));
            }
            var setupKey = trade.setupId() == null ? NO_SETUP : trade.setupId().toString();
            setups.computeIfAbsent(
                            setupKey, key -> new Tally(trade.setupId() == null ? NO_SETUP_LABEL : trade.setupName()))
                    .add(trade);
            instruments
                    .computeIfAbsent(trade.instrumentId().toString(), key -> new Tally(trade.symbol()))
                    .add(trade);
            var entry = trade.openedAt().atZone(zone);
            weekdays.get(entry.getDayOfWeek().getValue() - 1).add(trade);
            hours.get(entry.getHour()).add(trade);
            for (var mistake : trade.mistakes()) {
                mistakes.computeIfAbsent(mistake.mistakeId(), id -> new MistakeTally(mistake))
                        .add(mistake.costR());
            }
        }

        return new TradeStatistics(
                all.count,
                all.wins,
                all.losses,
                all.count - all.wins - all.losses,
                ratio(all.wins, all.wins + all.losses),
                winR.meanR(),
                lossR.meanR(),
                all.meanR(),
                money ? divide(all.sumNet, BigDecimal.valueOf(all.count)) : null,
                money ? round(all.sumNet) : null,
                currencies.size() == 1 ? currencies.first() : null,
                mixed,
                money && all.losses > 0 ? divide(winningNet, losingNet.abs()) : null,
                all.countR > 0 ? round(curveR.drawdown) : null,
                money ? round(curve.drawdown) : null,
                longestWin,
                longestLoss,
                all.count - all.countR,
                rows(setups, money),
                mistakes.values().stream()
                        .map(MistakeTally::breakdown)
                        .sorted(MOST_FREQUENT_FIRST)
                        .toList(),
                rows(instruments, money),
                weekdayRows(weekdays, money),
                hourRows(hours, money),
                equity);
    }

    private static List<Breakdown> rows(Map<String, Tally> tallies, boolean money) {
        return tallies.entrySet().stream()
                .map(entry -> entry.getValue().breakdown(entry.getKey(), entry.getValue().label, money))
                .sorted(LARGEST_FIRST)
                .toList();
    }

    private static List<Breakdown> weekdayRows(List<Tally> tallies, boolean money) {
        var rows = new ArrayList<Breakdown>();
        for (var day : DayOfWeek.values()) {
            rows.add(tallies.get(day.getValue() - 1)
                    .breakdown(day.name(), day.getDisplayName(TextStyle.FULL, Locale.ENGLISH), money));
        }
        return rows;
    }

    private static List<Breakdown> hourRows(List<Tally> tallies, boolean money) {
        var rows = new ArrayList<Breakdown>();
        for (var hour = 0; hour < tallies.size(); hour++) {
            rows.add(tallies.get(hour)
                    .breakdown(String.valueOf(hour), String.format(Locale.ROOT, "%02d:00", hour), money));
        }
        return rows;
    }

    private static List<Tally> tallies(int size) {
        var tallies = new ArrayList<Tally>(size);
        for (var i = 0; i < size; i++) {
            tallies.add(new Tally());
        }
        return tallies;
    }

    private static BigDecimal ratio(int part, int whole) {
        return whole == 0 ? null : divide(BigDecimal.valueOf(part), BigDecimal.valueOf(whole));
    }

    /** The exact quotient rounded once to {@value #SCALE} decimals. */
    private static BigDecimal divide(BigDecimal dividend, BigDecimal divisor) {
        return dividend.divide(divisor, SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal round(BigDecimal value) {
        return value.setScale(SCALE, RoundingMode.HALF_UP);
    }

    /** Counts and exact sums of a group of Trades. */
    private static final class Tally {

        private final String label;
        private int count;
        private int wins;
        private int losses;
        private int countR;
        private BigDecimal sumR = BigDecimal.ZERO;
        private BigDecimal sumNet = BigDecimal.ZERO;

        private Tally() {
            this(null);
        }

        private Tally(String label) {
            this.label = label;
        }

        private void add(ClosedTrade trade) {
            count++;
            var sign = trade.netResult().signum();
            if (sign > 0) {
                wins++;
            } else if (sign < 0) {
                losses++;
            }
            sumNet = sumNet.add(trade.netResult());
            if (trade.rMultiple() != null) {
                countR++;
                sumR = sumR.add(trade.rMultiple());
            }
        }

        private BigDecimal meanR() {
            return countR == 0 ? null : divide(sumR, BigDecimal.valueOf(countR));
        }

        private Breakdown breakdown(String key, String rowLabel, boolean money) {
            return new Breakdown(
                    key,
                    rowLabel,
                    count,
                    wins,
                    losses,
                    ratio(wins, wins + losses),
                    meanR(),
                    countR == 0 ? null : round(sumR),
                    money && count > 0 ? round(sumNet) : null);
        }
    }

    /** A cumulative result with its running peak (from 0) and the largest fall from it. */
    private static final class Curve {

        private BigDecimal cumulative = BigDecimal.ZERO;
        private BigDecimal peak = BigDecimal.ZERO;
        private BigDecimal drawdown = BigDecimal.ZERO;

        private void add(BigDecimal value) {
            cumulative = cumulative.add(value);
            peak = peak.max(cumulative);
            drawdown = drawdown.max(peak.subtract(cumulative));
        }
    }

    /** The Trades carrying one Mistake and the sum of their estimated costs. */
    private static final class MistakeTally {

        private final ClosedTrade.TradeMistake mistake;
        private int count;
        private BigDecimal totalCostR;

        private MistakeTally(ClosedTrade.TradeMistake mistake) {
            this.mistake = mistake;
        }

        private void add(BigDecimal costR) {
            count++;
            if (costR != null) {
                totalCostR = totalCostR == null ? costR : totalCostR.add(costR);
            }
        }

        private MistakeBreakdown breakdown() {
            return new MistakeBreakdown(
                    mistake.mistakeId(),
                    mistake.name(),
                    mistake.group(),
                    count,
                    totalCostR == null ? null : round(totalCostR));
        }
    }
}
