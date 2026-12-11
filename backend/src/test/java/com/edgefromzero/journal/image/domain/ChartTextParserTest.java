package com.edgefromzero.journal.image.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * JRN-07: the parser on OCR texts of an MT5 trade window and of TradingView's long and short position tools (fixtures in
 * {@code /journal/chart-reading/}, written in the shape {@code tesseract --psm 11} gives: one text block per line), and
 * on the loose labels and the edge cases.
 */
class ChartTextParserTest {

    private static final List<String> SYMBOLS = List.of("EURUSD", "GBPUSD", "USDJPY", "XAUUSD", "US30", "NAS100");

    private static String fixture(String name) throws IOException {
        try (var in = Objects.requireNonNull(
                ChartTextParserTest.class.getResourceAsStream("/journal/chart-reading/" + name), name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static BigDecimal decimal(ReadField<BigDecimal> field) {
        return field == null ? null : field.value();
    }

    @Test
    void parse_mt5TradeWindow_readsEveryField() throws IOException {
        var reading = ChartTextParser.parse(fixture("mt5-trade-window.txt"), SYMBOLS);

        assertThat(reading.symbol().value()).isEqualTo("XAUUSD");
        assertThat(reading.symbol().confidence()).isEqualTo(ChartTextParser.HIGH);
        assertThat(reading.symbol().sourceText()).isEqualTo("XAUUSD,H1");
        assertThat(reading.timeframe().value()).isEqualTo("H1");
        assertThat(reading.direction().value()).isEqualTo("LONG");
        assertThat(reading.direction().confidence()).isEqualTo(ChartTextParser.HIGH);
        assertThat(decimal(reading.entry())).isEqualByComparingTo("2041.35");
        assertThat(decimal(reading.stopLoss())).isEqualByComparingTo("2035.00");
        assertThat(decimal(reading.takeProfit())).isEqualByComparingTo("2055.00");
        assertThat(reading.time().value()).isEqualTo(LocalDateTime.of(2026, 12, 1, 8, 15, 32));
        assertThat(reading.time().sourceText()).startsWith("2026.12.01 08:15:32 buy 0.10 2041.35");
    }

    @Test
    void parse_tradingViewLongPosition_findsEntryStopAndTargetFromTheDistances() throws IOException {
        var reading = ChartTextParser.parse(fixture("tradingview-long.txt"), SYMBOLS);

        assertThat(reading.symbol().value()).isEqualTo("XAUUSD");
        assertThat(reading.timeframe().value()).isEqualTo("H1");
        assertThat(reading.direction().value()).isEqualTo("LONG");
        assertThat(reading.direction().confidence()).isEqualTo(ChartTextParser.GOOD);
        assertThat(decimal(reading.entry())).isEqualByComparingTo("2041.35");
        assertThat(decimal(reading.stopLoss())).isEqualByComparingTo("2035.000");
        assertThat(decimal(reading.takeProfit())).isEqualByComparingTo("2055.000");
        assertThat(reading.takeProfit().sourceText()).startsWith("Target: 13.650 (0.67%)");
        assertThat(reading.time()).isNull();
    }

    @Test
    void parse_tradingViewShortPosition_readsAShort() throws IOException {
        var reading = ChartTextParser.parse(fixture("tradingview-short.txt"), SYMBOLS);

        assertThat(reading.symbol().value()).isEqualTo("EURUSD");
        assertThat(reading.timeframe().value()).isEqualTo("M15");
        assertThat(reading.direction().value()).isEqualTo("SHORT");
        assertThat(decimal(reading.entry())).isEqualByComparingTo("1.08450");
        assertThat(decimal(reading.stopLoss())).isEqualByComparingTo("1.08570");
        assertThat(decimal(reading.takeProfit())).isEqualByComparingTo("1.08200");
    }

    @Test
    void parse_symbolNotAnInstrumentOfTheMember_answersNoSymbolButTheTimeframe() throws IOException {
        var reading = ChartTextParser.parse(fixture("mt5-trade-window.txt"), List.of("EURUSD"));

        assertThat(reading.symbol()).isNull();
        assertThat(reading.timeframe().value()).isEqualTo("H1");
        assertThat(reading.timeframe().confidence()).isEqualTo(ChartTextParser.MEDIUM);
    }

    @Test
    void parse_brokerSuffixOrExchangePrefix_isTheMembersSymbol() {
        assertThat(ChartTextParser.parse("XAUUSDm,M15", SYMBOLS).symbol().value())
                .isEqualTo("XAUUSD");
        assertThat(ChartTextParser.parse("eurusd.pro,D1", SYMBOLS).symbol().value())
                .isEqualTo("EURUSD");
        var tradingView = ChartTextParser.parse("OANDA:XAUUSD, 240, OANDA", SYMBOLS);
        assertThat(tradingView.symbol().value()).isEqualTo("XAUUSD");
        assertThat(tradingView.timeframe().value()).isEqualTo("H4");
        assertThat(ChartTextParser.parse("XAUUSD · 1D", SYMBOLS).timeframe().value())
                .isEqualTo("D1");
        assertThat(ChartTextParser.parse("XAUUSD, 1M", SYMBOLS).timeframe().value())
                .isEqualTo("MN1");
    }

    @Test
    void resolve_prefersTheLongestSymbolAndRefusesALongTail() {
        assertThat(ChartTextParser.resolve("NAS100.cash", List.of("NAS", "NAS100")))
                .isNull();
        assertThat(ChartTextParser.resolve("NAS100.r", List.of("NAS", "NAS100")))
                .isEqualTo("NAS100");
        assertThat(ChartTextParser.resolve("XAUUSDXYZ1", List.of("XAUUSD"))).isNull();
    }

    @Test
    void parse_symbolOnlyInTheText_isLessSure() {
        var one = ChartTextParser.parse("Gold XAUUSD daily chart", SYMBOLS);
        assertThat(one.symbol().value()).isEqualTo("XAUUSD");
        assertThat(one.symbol().confidence()).isEqualTo(ChartTextParser.MEDIUM);
        assertThat(one.timeframe()).isNull();

        var two = ChartTextParser.parse("EURUSD vs GBPUSD", SYMBOLS);
        assertThat(two.symbol().value()).isEqualTo("EURUSD");
        assertThat(two.symbol().confidence()).isEqualTo(ChartTextParser.LOW);
    }

    @Test
    void parse_looseLabelsWithDecimalCommas_areRead() {
        var reading = ChartTextParser.parse(
                "sell\nStop Loss: 1,0880\nTake Profit: 1,0800\nEntry price: 1,0850\n2026-11-30 21:05", SYMBOLS);

        assertThat(reading.direction().value()).isEqualTo("SHORT");
        assertThat(reading.direction().confidence()).isEqualTo(ChartTextParser.LOW);
        assertThat(decimal(reading.entry())).isEqualByComparingTo("1.0850");
        assertThat(reading.entry().confidence()).isEqualTo(ChartTextParser.MEDIUM);
        assertThat(decimal(reading.stopLoss())).isEqualByComparingTo("1.0880");
        assertThat(decimal(reading.takeProfit())).isEqualByComparingTo("1.0800");
        assertThat(reading.time().value()).isEqualTo(LocalDateTime.of(2026, 11, 30, 21, 5));
        assertThat(reading.time().confidence()).isEqualTo(ChartTextParser.LOW);
    }

    @Test
    void parse_levelsOnTheWrongSideOfTheEntry_areDropped() {
        var reading = ChartTextParser.parse("#555 buy 1.00 1950.00 sl: 1960.00 tp: 1970.00", SYMBOLS);

        assertThat(reading.direction().value()).isEqualTo("LONG");
        assertThat(decimal(reading.entry())).isEqualByComparingTo("1950.00");
        assertThat(reading.stopLoss()).isNull();
        assertThat(decimal(reading.takeProfit())).isEqualByComparingTo("1970.00");
    }

    @Test
    void parse_bothSidesShownOrNoTriple_answersNoDirectionOrPrices() {
        var panel = ChartTextParser.parse("SELL 2041.20 BUY 2041.55", SYMBOLS);
        assertThat(panel.direction()).isNull();
        assertThat(panel.entry()).isNull();

        var tool = ChartTextParser.parse("Long Position Target: 10.0 (1%) Stop: 5.0 (0.5%) 1.5 2.5", SYMBOLS);
        assertThat(tool.direction().value()).isEqualTo("LONG");
        assertThat(tool.direction().confidence()).isEqualTo(ChartTextParser.MEDIUM);
        assertThat(tool.entry()).isNull();
        assertThat(tool.stopLoss()).isNull();
    }

    @Test
    void parse_impossibleDateOrNumbersAsTimeframe_areIgnored() {
        var reading = ChartTextParser.parse("2026.13.45 10:00 EURUSD, 1.0845", SYMBOLS);

        assertThat(reading.time()).isNull();
        assertThat(reading.timeframe()).isNull();
        assertThat(reading.symbol().value()).isEqualTo("EURUSD");
    }

    @Test
    void parse_blankOrNullText_isEmpty() {
        assertThat(ChartTextParser.parse(null, SYMBOLS)).isSameAs(ChartReading.EMPTY);
        assertThat(ChartTextParser.parse(" \n ", SYMBOLS).isEmpty()).isTrue();
        assertThat(ChartTextParser.parse("nothing to see", SYMBOLS).isEmpty()).isTrue();
        assertThat(ChartReading.EMPTY.isEmpty()).isTrue();
    }

    @Test
    void flatten_joinsLinesAndNormalisesSeparators() {
        assertThat(ChartTextParser.flatten("Balance:\n 10,028.50\t1,0850  2500, Amount"))
                .isEqualTo("Balance: 10028.50 1.0850 2500, Amount");
    }

    @Test
    void readField_checksConfidenceAndCapsTheSourceText() {
        assertThatThrownBy(() -> new ReadField<>("X", 1.5, "")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReadField<>("X", Double.NaN, "")).isInstanceOf(IllegalArgumentException.class);
        assertThat(new ReadField<>("X", 0.5, null).sourceText()).isEmpty();
        assertThat(new ReadField<>("X", 0.5, " " + "a".repeat(200)).sourceText())
                .hasSize(ReadField.MAX_SOURCE_TEXT);
    }
}
