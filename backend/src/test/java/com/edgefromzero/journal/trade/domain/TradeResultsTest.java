package com.edgefromzero.journal.trade.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Decision 8 against hand-computed figures. XAUUSD: tick 0.01 worth 1 USD per lot; USDJPY: tick 0.001 worth 0.67 USD
 * per lot (the defaults of JRN-01).
 */
class TradeResultsTest {

    static final InstrumentSpec XAUUSD = InstrumentSpec.of("XAUUSD", "100", "0.01", "1", 2, "USD");
    static final InstrumentSpec USDJPY = InstrumentSpec.of("USDJPY", "100000", "0.001", "0.67", 3, "JPY");
    static final Instant ENTRY = Instant.parse("2026-12-01T08:00:00Z");

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    private static Exit exit(String price, String size, String result) {
        return new Exit(ENTRY.plusSeconds(60), d(price), d(size), d(result), false);
    }

    private static Execution execution(String entry, String size, String initialSl) {
        return new Execution(ENTRY, d(entry), d(size), initialSl == null ? null : d(initialSl), null, null, null);
    }

    @Test
    void exitResult_longXauusdTenDollarsUpOneLot_isThousand() {
        var result = TradeResults.exitResult(Direction.LONG, d("2000.00"), d("2010.00"), d("1"), XAUUSD);

        assertThat(result).isEqualByComparingTo("1000");
        assertThat(result.scale()).isEqualTo(4);
    }

    @Test
    void of_shortXauusdTwoPartialExitsWithCosts_isHandComputed() {
        // Short 2 lots at 2000.00, SL 2005.00: 1 lot out at 1990.00 (+10 → +1000), 1 lot at 2002.00 (−2 → −200).
        var exits = List.of(exit("1990.00", "1", "1000"), exit("2002.00", "1", "-200"));

        var figures = TradeResults.of(
                Direction.SHORT, execution("2000.00", "2", "2005.00"), exits, true, d("-7"), d("-1.5"), XAUUSD);

        assertThat(figures.grossResult()).isEqualByComparingTo("800");
        assertThat(figures.netResult()).isEqualByComparingTo("791.5");
        assertThat(figures.initialRisk()).isEqualByComparingTo("1000"); // 5 / 0.01 × 1 × 2
        assertThat(figures.rMultiple()).isEqualByComparingTo("0.8"); // (10 × 1 − 2 × 1) / (5 × 2)
    }

    @Test
    void exitResult_shortXauusdTwoDollarsAgainst_isNegative() {
        assertThat(TradeResults.exitResult(Direction.SHORT, d("2000.00"), d("2002.00"), d("1"), XAUUSD))
                .isEqualByComparingTo("-200");
    }

    @Test
    void of_longUsdjpy_isHandComputed() {
        // Long 0.5 lot at 150.000, SL 149.500, out at 151.250: 1250 ticks × 0.67 × 0.5 = 418.75.
        var result = TradeResults.exitResult(Direction.LONG, d("150.000"), d("151.250"), d("0.5"), USDJPY);
        var figures = TradeResults.of(
                Direction.LONG,
                execution("150.000", "0.5", "149.500"),
                List.of(exit("151.250", "0.5", result.toPlainString())),
                true,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                USDJPY);

        assertThat(result).isEqualByComparingTo("418.75");
        assertThat(figures.initialRisk()).isEqualByComparingTo("167.5"); // 500 ticks × 0.67 × 0.5
        assertThat(figures.rMultiple()).isEqualByComparingTo("2.5"); // 1.25 × 0.5 / (0.5 × 0.5)
    }

    @Test
    void of_shortUsdjpyPartialExits_roundsRHalfUpToFourDecimals() {
        // Short 0.3 at 150.123, SL 150.456: 0.1 out at 149.900 (223 ticks), 0.2 at 150.000 (123 ticks).
        var first = TradeResults.exitResult(Direction.SHORT, d("150.123"), d("149.900"), d("0.1"), USDJPY);
        var second = TradeResults.exitResult(Direction.SHORT, d("150.123"), d("150.000"), d("0.2"), USDJPY);
        var figures = TradeResults.of(
                Direction.SHORT,
                execution("150.123", "0.3", "150.456"),
                List.of(exit("149.900", "0.1", first.toPlainString()), exit("150.000", "0.2", second.toPlainString())),
                true,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                USDJPY);

        assertThat(first).isEqualByComparingTo("14.941"); // 223 × 0.67 × 0.1
        assertThat(second).isEqualByComparingTo("16.482"); // 123 × 0.67 × 0.2
        assertThat(figures.grossResult()).isEqualByComparingTo("31.423");
        // (0.223 × 0.1 + 0.123 × 0.2) / (0.333 × 0.3) = 0.0469 / 0.0999 = 0.46946…
        assertThat(figures.rMultiple()).isEqualByComparingTo("0.4695");
    }

    @Test
    void exitResult_belowHalfAHundredthOfACent_roundsHalfUp() {
        // One tick × 0.67 × 0.0001 lot = 0.000067 → 0.0001.
        assertThat(TradeResults.exitResult(Direction.LONG, d("150.000"), d("150.001"), d("0.0001"), USDJPY))
                .isEqualByComparingTo("0.0001");
    }

    @Test
    void rMultiple_withoutInitialSlOrAtTheEntry_isNull() {
        var exits = List.of(exit("2010.00", "1", "1000"));

        assertThat(TradeResults.rMultiple(Direction.LONG, d("2000.00"), null, d("1"), exits))
                .isNull();
        assertThat(TradeResults.rMultiple(Direction.LONG, d("2000.00"), d("2000.0"), d("1"), exits))
                .isNull();
        assertThat(TradeResults.initialRisk(d("2000.00"), null, d("1"), XAUUSD)).isNull();
    }

    @Test
    void of_notClosed_hasOnlyTheInitialRisk() {
        var figures = TradeResults.of(
                Direction.LONG,
                execution("2000.00", "1", "1990.00"),
                List.of(),
                false,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                XAUUSD);

        assertThat(figures.grossResult()).isNull();
        assertThat(figures.netResult()).isNull();
        assertThat(figures.rMultiple()).isNull();
        assertThat(figures.initialRisk()).isEqualByComparingTo("1000");
    }

    @Test
    void rMultiple_outOfItsColumn_isRejected() {
        var exits = List.of(exit("99999999", "1", "0"));

        assertThatThrownBy(() -> TradeResults.rMultiple(Direction.LONG, d("1"), d("0.99999999"), d("1"), exits))
                .isInstanceOf(TradeRejectedException.class);
    }

    @Test
    void exitResult_outOfItsColumn_isRejected() {
        var huge = InstrumentSpec.of("HUGE", "1", "0.00000001", "1000000", 8, "USD");

        assertThatThrownBy(
                        () -> TradeResults.exitResult(Direction.LONG, d("1"), d("999999999999"), d("9999999999"), huge))
                .isInstanceOf(TradeRejectedException.class);
    }
}
