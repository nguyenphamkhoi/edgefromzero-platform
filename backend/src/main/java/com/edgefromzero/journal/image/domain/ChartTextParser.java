package com.edgefromzero.journal.image.domain;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps the text an OCR engine read from a chart screenshot to the fields of a {@link ChartReading} (JRN-07, ADR 0019).
 * Pure: no I/O, no clock. It knows three layouts:
 *
 * <ul>
 *   <li>MT5: the chart title {@code XAUUSD,H1}, the position line {@code #123456789 buy 0.10 2041.35}, the line labels
 *       {@code sl 2035.00} / {@code tp 2055.00} and a row of the Trade tab ({@code 2026.12.01 08:15:32 buy 0.10 2041.35
 *       2035.00 2055.00});
 *   <li>TradingView: the header {@code XAUUSD · 1h · OANDA} (or {@code XAUUSD, 60}) and the long or short position tool's
 *       labels {@code Target: 13.650 (0.67%)} and {@code Stop: 6.350 (0.31%)}, whose entry, stop-loss and take-profit are
 *       the three prices of the price scale that lie these distances apart;
 *   <li>loose labels ({@code Stop Loss: …}, {@code Entry: …}) and a lone {@code buy} or {@code sell}, with less
 *       confidence.
 * </ul>
 *
 * A symbol is answered only when it is one of the member's Instrument symbols (a broker suffix such as {@code m} or
 * {@code .r} is allowed); a stop-loss or take-profit on the wrong side of the entry is dropped. The text is never logged.
 */
public final class ChartTextParser {

    static final double HIGH = 0.9;
    static final double GOOD = 0.8;
    static final double MEDIUM = 0.7;
    static final double LOW = 0.5;

    private static final int CI = Pattern.CASE_INSENSITIVE;
    private static final String NUMBER = "(\\d+(?:\\.\\d+)?)";
    private static final String PRICE = "(\\d+\\.\\d+)";
    private static final String DATE_TIME = "(\\d{4})[./-](\\d{2})[./-](\\d{2})\\s+(\\d{2}):(\\d{2})(?::(\\d{2}))?";

    /** MT5's chart title or TradingView's header: a symbol, then the timeframe. */
    private static final Pattern HEADER = Pattern.compile("(?<![A-Za-z0-9])([A-Za-z][A-Za-z0-9._:!]{2,30})\\s*[,·•]\\s*"
            + "(MN1|MN|M30|M15|M5|M1|H4|H1|D1|W1|\\d{1,3}[mhDWM]?|[DWM])(?![A-Za-z0-9.])");

    private static final Pattern WORD = Pattern.compile("(?<![A-Za-z0-9])[A-Za-z][A-Za-z0-9._]{2,24}");

    /** A row of MT5's Trade or History tab: open time, side, volume, price, then S / L and T / P. */
    private static final Pattern MT5_ROW = Pattern.compile(
            DATE_TIME + "\\s+(buy|sell)(?:\\s+(?:limit|stop))?\\s+" + NUMBER + "\\s+" + PRICE + "(?:\\s+" + PRICE
                    + "\\s+" + PRICE + ")?",
            CI);

    /** MT5's position line on the chart or in a dialog: ticket, side, volume, an optional symbol, the open price. */
    private static final Pattern MT5_POSITION = Pattern.compile(
            "(?<![\\d.])#?\\d{3,}\\s+(buy|sell)\\s+" + NUMBER + "\\s+(?:[A-Za-z][A-Za-z0-9._]{2,24}\\s+)?(?:at\\s+)?"
                    + PRICE,
            CI);

    private static final Pattern STOP_LOSS =
            Pattern.compile("(?<![A-Za-z])(?:s\\s*/\\s*l|sl|stop\\s*loss)\\s*[:=]?\\s*" + NUMBER, CI);
    private static final Pattern TAKE_PROFIT =
            Pattern.compile("(?<![A-Za-z])(?:t\\s*/\\s*p|tp|take\\s*profit)\\s*[:=]?\\s*" + NUMBER, CI);
    private static final Pattern ENTRY_LABEL =
            Pattern.compile("(?<![A-Za-z])(?:open\\s*price|entry(?:\\s*price)?)\\s*[:=]?\\s*" + NUMBER, CI);

    private static final Pattern TV_TARGET =
            Pattern.compile("(?<![A-Za-z])target\\s*:?\\s*" + NUMBER + "\\s*\\(\\s*-?" + NUMBER + "\\s*%\\s*\\)", CI);
    private static final Pattern TV_STOP =
            Pattern.compile("(?<![A-Za-z])stop\\s*:\\s*" + NUMBER + "\\s*\\(\\s*-?" + NUMBER + "\\s*%\\s*\\)", CI);
    private static final Pattern TV_POSITION = Pattern.compile("(?<![A-Za-z])(long|short)\\s+position(?![A-Za-z])", CI);

    private static final Pattern PRICE_TOKEN = Pattern.compile("(?<![\\d.])\\d+\\.\\d+(?![\\d.])");
    private static final Pattern SIDE_WORD = Pattern.compile("(?<![A-Za-z])(buy|sell)(?![A-Za-z])", CI);
    private static final Pattern ANY_TIME = Pattern.compile("(?<!\\d)" + DATE_TIME, CI);
    private static final Pattern BROKER_SUFFIX = Pattern.compile("[._]?[A-Z0-9]{1,3}");

    private static final Map<String, String> TIMEFRAMES = Map.ofEntries(
            Map.entry("M1", "M1"),
            Map.entry("M5", "M5"),
            Map.entry("M15", "M15"),
            Map.entry("M30", "M30"),
            Map.entry("H1", "H1"),
            Map.entry("H4", "H4"),
            Map.entry("D1", "D1"),
            Map.entry("W1", "W1"),
            Map.entry("MN", "MN1"),
            Map.entry("MN1", "MN1"),
            Map.entry("1", "M1"),
            Map.entry("1m", "M1"),
            Map.entry("5", "M5"),
            Map.entry("5m", "M5"),
            Map.entry("15", "M15"),
            Map.entry("15m", "M15"),
            Map.entry("30", "M30"),
            Map.entry("30m", "M30"),
            Map.entry("60", "H1"),
            Map.entry("1h", "H1"),
            Map.entry("240", "H4"),
            Map.entry("4h", "H4"),
            Map.entry("D", "D1"),
            Map.entry("1D", "D1"),
            Map.entry("W", "W1"),
            Map.entry("1W", "W1"),
            Map.entry("M", "MN1"),
            Map.entry("1M", "MN1"));

    private ChartTextParser() {}

    /** The fields found in {@code text}; {@code symbols} are the member's Instrument symbols. */
    public static ChartReading parse(String text, Collection<String> symbols) {
        if (text == null || text.isBlank()) {
            return ChartReading.EMPTY;
        }
        var flat = flatten(text);
        var known = List.copyOf(symbols);

        ReadField<String> symbol = null;
        ReadField<String> timeframe = null;
        var header = HEADER.matcher(flat);
        while (header.find() && (symbol == null || timeframe == null)) {
            var found = resolve(header.group(1), known);
            if (found != null && symbol == null) {
                symbol = new ReadField<>(found, HIGH, header.group());
            }
            var tf = TIMEFRAMES.get(header.group(2));
            if (tf != null && timeframe == null && (found != null || symbol == null)) {
                timeframe = new ReadField<>(tf, found != null ? HIGH : MEDIUM, header.group());
            }
        }
        if (symbol == null) {
            symbol = symbolInText(flat, known);
        }

        ReadField<String> direction = null;
        ReadField<BigDecimal> entry = null;
        ReadField<BigDecimal> stopLoss = null;
        ReadField<BigDecimal> takeProfit = null;
        ReadField<LocalDateTime> time = null;

        var row = MT5_ROW.matcher(flat);
        if (row.find()) {
            time = dateTime(row, 1, GOOD);
            direction = side(row.group(7), HIGH, row.group());
            entry = price(row.group(9), HIGH, row.group());
            if (row.group(10) != null) {
                stopLoss = price(row.group(10), HIGH, row.group());
                takeProfit = price(row.group(11), HIGH, row.group());
            }
        }
        var position = MT5_POSITION.matcher(flat);
        if (position.find()) {
            direction = firstOf(direction, side(position.group(1), HIGH, position.group()));
            entry = firstOf(entry, price(position.group(3), HIGH, position.group()));
        }
        stopLoss = firstOf(stopLoss, labelled(STOP_LOSS, flat, HIGH));
        takeProfit = firstOf(takeProfit, labelled(TAKE_PROFIT, flat, HIGH));
        entry = firstOf(entry, labelled(ENTRY_LABEL, flat, MEDIUM));

        var tool = positionTool(flat);
        if (tool != null) {
            direction = firstOf(direction, tool.direction());
            entry = firstOf(entry, tool.entry());
            stopLoss = firstOf(stopLoss, tool.stopLoss());
            takeProfit = firstOf(takeProfit, tool.takeProfit());
        }
        var named = TV_POSITION.matcher(flat);
        if (named.find()) {
            direction =
                    firstOf(direction, new ReadField<>(named.group(1).toUpperCase(Locale.ROOT), MEDIUM, named.group()));
        }
        direction = firstOf(direction, loneSide(flat));
        if (time == null) {
            var any = ANY_TIME.matcher(flat);
            if (any.find()) {
                time = dateTime(any, 1, LOW);
            }
        }

        if (direction != null && entry != null) {
            var longTrade = "LONG".equals(direction.value());
            var entryPrice = entry.value();
            if (stopLoss != null && (stopLoss.value().compareTo(entryPrice) < 0) != longTrade) {
                stopLoss = null;
            }
            if (takeProfit != null && (takeProfit.value().compareTo(entryPrice) > 0) != longTrade) {
                takeProfit = null;
            }
        }
        return new ChartReading(symbol, timeframe, direction, entry, stopLoss, takeProfit, time);
    }

    /**
     * One line of text: whitespace runs become one space (OCR in sparse mode puts most words on lines of their own), a
     * thousands separator before a decimal point is removed ({@code 10,028.50}) and a decimal comma becomes a point.
     */
    static String flatten(String text) {
        var flat = text.replaceAll("\\s+", " ").strip();
        flat = flat.replaceAll("(?<=\\d),(?=\\d{3}(?:\\.|\\d{3}))", "");
        return flat.replaceAll("(?<=\\d),(?=\\d)", ".");
    }

    /** The member's symbol {@code candidate} stands for: equal ignoring case, or that symbol plus a broker suffix. */
    static String resolve(String candidate, List<String> symbols) {
        var plain = candidate.substring(candidate.lastIndexOf(':') + 1).toUpperCase(Locale.ROOT);
        String best = null;
        for (var symbol : symbols) {
            var upper = symbol.toUpperCase(Locale.ROOT);
            if (plain.equals(upper)) {
                return symbol;
            }
            if (plain.startsWith(upper)
                    && BROKER_SUFFIX.matcher(plain.substring(upper.length())).matches()
                    && (best == null || upper.length() > best.length())) {
                best = symbol;
            }
        }
        return best;
    }

    /** A member's symbol written anywhere in the text: sure only when it is the one symbol there. */
    private static ReadField<String> symbolInText(String flat, List<String> symbols) {
        var found = new LinkedHashSet<String>();
        String source = null;
        var words = WORD.matcher(flat);
        while (words.find()) {
            var symbol = resolve(words.group(), symbols);
            if (symbol != null) {
                if (found.isEmpty()) {
                    source = words.group();
                }
                found.add(symbol);
            }
        }
        if (found.isEmpty()) {
            return null;
        }
        return new ReadField<>(found.getFirst(), found.size() == 1 ? MEDIUM : LOW, source);
    }

    private record PositionTool(
            ReadField<String> direction,
            ReadField<BigDecimal> entry,
            ReadField<BigDecimal> stopLoss,
            ReadField<BigDecimal> takeProfit) {}

    /**
     * TradingView's position tool: the labels give the distances to the target and the stop; the entry is the price of
     * the scale from which one other price lies the target's distance away and another the stop's distance the other
     * way. Above the entry the target makes a long, below it a short.
     */
    private static PositionTool positionTool(String flat) {
        var target = TV_TARGET.matcher(flat);
        var stop = TV_STOP.matcher(flat);
        if (!target.find() || !stop.find()) {
            return null;
        }
        var targetDistance = new BigDecimal(target.group(1));
        var stopDistance = new BigDecimal(stop.group(1));
        var prices = new ArrayList<BigDecimal>();
        var tokens = PRICE_TOKEN.matcher(flat);
        while (tokens.find()) {
            if (!inside(tokens.start(), target) && !inside(tokens.start(), stop)) {
                prices.add(new BigDecimal(tokens.group()));
            }
        }
        var source = target.group() + " " + stop.group();
        for (var entry : prices) {
            for (var longTrade : new boolean[] {true, false}) {
                var tp = longTrade ? entry.add(targetDistance) : entry.subtract(targetDistance);
                var sl = longTrade ? entry.subtract(stopDistance) : entry.add(stopDistance);
                var tpPrice = near(prices, tp, entry, targetDistance);
                var slPrice = near(prices, sl, entry, stopDistance);
                if (tpPrice != null && slPrice != null) {
                    return new PositionTool(
                            new ReadField<>(longTrade ? "LONG" : "SHORT", GOOD, source),
                            new ReadField<>(entry, GOOD, entry.toPlainString()),
                            new ReadField<>(slPrice, GOOD, stop.group() + " " + slPrice.toPlainString()),
                            new ReadField<>(tpPrice, GOOD, target.group() + " " + tpPrice.toPlainString()));
                }
            }
        }
        return null;
    }

    private static boolean inside(int index, Matcher match) {
        return index >= match.start() && index < match.end();
    }

    /** A price of the scale within one unit of the last decimal shown of {@code wanted}. */
    private static BigDecimal near(List<BigDecimal> prices, BigDecimal wanted, BigDecimal entry, BigDecimal distance) {
        for (var price : prices) {
            var scale = Math.min(Math.min(entry.scale(), distance.scale()), price.scale());
            var unit = BigDecimal.ONE.movePointLeft(Math.max(scale, 0));
            if (price.compareTo(entry) != 0 && price.subtract(wanted).abs().compareTo(unit) < 0) {
                return price;
            }
        }
        return null;
    }

    /** A lone {@code buy} or {@code sell} (a one-click panel shows both, which says nothing). */
    private static ReadField<String> loneSide(String flat) {
        var sides = new LinkedHashSet<String>();
        String source = null;
        var words = SIDE_WORD.matcher(flat);
        while (words.find()) {
            if (sides.isEmpty()) {
                source = words.group();
            }
            sides.add(words.group(1).toLowerCase(Locale.ROOT));
        }
        return sides.size() == 1 ? side(sides.getFirst(), LOW, source) : null;
    }

    private static ReadField<BigDecimal> labelled(Pattern label, String flat, double confidence) {
        var match = label.matcher(flat);
        return match.find() ? price(match.group(1), confidence, match.group()) : null;
    }

    private static ReadField<String> side(String word, double confidence, String source) {
        return new ReadField<>("buy".equalsIgnoreCase(word) ? "LONG" : "SHORT", confidence, source);
    }

    private static ReadField<BigDecimal> price(String number, double confidence, String source) {
        var value = new BigDecimal(number);
        return value.signum() > 0 ? new ReadField<>(value, confidence, source) : null;
    }

    private static ReadField<LocalDateTime> dateTime(Matcher match, int first, double confidence) {
        try {
            var value = LocalDateTime.of(
                    Integer.parseInt(match.group(first)),
                    Integer.parseInt(match.group(first + 1)),
                    Integer.parseInt(match.group(first + 2)),
                    Integer.parseInt(match.group(first + 3)),
                    Integer.parseInt(match.group(first + 4)),
                    match.group(first + 5) == null ? 0 : Integer.parseInt(match.group(first + 5)));
            return new ReadField<>(value, confidence, match.group().strip());
        } catch (DateTimeException notADate) {
            return null;
        }
    }

    private static <T> ReadField<T> firstOf(ReadField<T> found, ReadField<T> other) {
        return found != null ? found : other;
    }
}
