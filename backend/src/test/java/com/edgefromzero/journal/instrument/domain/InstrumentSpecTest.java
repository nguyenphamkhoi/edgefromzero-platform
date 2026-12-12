package com.edgefromzero.journal.instrument.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class InstrumentSpecTest {

    @Test
    void of_validFields_areKept() {
        var spec = InstrumentSpec.of(" ger40.cash ", "1", "0.1", "0.1", 1, "EUR");

        assertThat(spec.symbol()).isEqualTo("ger40.cash");
        assertThat(spec.contractSize()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(spec.tickSize()).isEqualByComparingTo(new BigDecimal("0.1"));
        assertThat(spec.digits()).isEqualTo(1);
        assertThat(spec.quoteCurrency()).isEqualTo("EUR");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "EUR/USD", "EUR USD", "x123456789012345678901"})
    void of_badSymbol_isRefused(String symbol) {
        assertThatThrownBy(() -> InstrumentSpec.of(symbol, "1", "1", "1", 2, "USD"))
                .isInstanceOf(InstrumentRejectedException.class)
                .hasMessageContaining("symbol");
    }

    @Test
    void of_zeroOrTooPreciseSizes_areRefused() {
        assertThatThrownBy(() -> InstrumentSpec.of("A", "0", "1", "1", 2, "USD"))
                .hasMessage("contractSize must be greater than 0.");
        assertThatThrownBy(() -> InstrumentSpec.of("A", "1", "0.000000001", "1", 2, "USD"))
                .hasMessage("tickSize may have at most 8 decimals.");
        assertThatThrownBy(() -> InstrumentSpec.of("A", "1", "1", "0.00001", 2, "USD"))
                .hasMessage("tickValue may have at most 4 decimals.");
        assertThatThrownBy(() -> InstrumentSpec.of("A", "1", "1", "-1", 2, "USD"))
                .hasMessage("tickValue must be greater than 0.");
        assertThatThrownBy(() -> InstrumentSpec.of("A", null, "1", "1", 2, "USD"))
                .hasMessageContaining("contractSize must be a decimal");
    }

    @Test
    void of_badDigitsOrCurrency_areRefused() {
        assertThatThrownBy(() -> InstrumentSpec.of("A", "1", "1", "1", 9, "USD"))
                .hasMessage("digits must be 0 to 8.");
        assertThatThrownBy(() -> InstrumentSpec.of("A", "1", "1", "1", -1, "USD"))
                .hasMessage("digits must be 0 to 8.");
        assertThatThrownBy(() -> InstrumentSpec.of("A", "1", "1", "1", null, "USD"))
                .hasMessage("digits must be 0 to 8.");
        assertThatThrownBy(() -> InstrumentSpec.of("A", "1", "1", "1", 2, "usd"))
                .hasMessageContaining("quoteCurrency");
        assertThatThrownBy(() -> InstrumentSpec.of("A", "1", "1", "1", 2, null)).hasMessageContaining("quoteCurrency");
    }

    @Test
    void defaults_areTheSevenOfTheSpecWithTheirValues() {
        assertThat(DefaultInstruments.ALL)
                .extracting(DefaultInstrument::seedKey)
                .containsExactly("XAUUSD", "EURUSD", "GBPUSD", "USDJPY", "US30", "NAS100", "BTCUSD");
        var usdjpy = DefaultInstruments.ALL.get(3).spec();
        assertThat(usdjpy.contractSize()).isEqualByComparingTo("100000");
        assertThat(usdjpy.tickSize()).isEqualByComparingTo("0.001");
        assertThat(usdjpy.tickValue()).isEqualByComparingTo("0.67");
        assertThat(usdjpy.digits()).isEqualTo(3);
        assertThat(usdjpy.quoteCurrency()).isEqualTo("JPY");
        var gold = DefaultInstruments.ALL.get(0).spec();
        assertThat(gold.contractSize()).isEqualByComparingTo("100");
        assertThat(gold.tickSize()).isEqualByComparingTo("0.01");
        assertThat(gold.tickValue()).isEqualByComparingTo("1");
        assertThat(gold.digits()).isEqualTo(2);
    }

    @Test
    void instrument_fromDefaultAndChange_keepSeedKeyAndCreationTime() {
        var now = Instant.parse("2026-12-13T08:00:00Z");
        var instrument =
                Instrument.fromDefault(UUID.randomUUID(), UUID.randomUUID(), DefaultInstruments.ALL.get(0), now);

        instrument.change(InstrumentSpec.of("XAUUSD", "100", "0.01", "0.9", 2, "USD"), now.plusSeconds(5));

        assertThat(instrument.seedKey()).isEqualTo("XAUUSD");
        assertThat(instrument.spec().tickValue()).isEqualByComparingTo("0.9");
        assertThat(instrument.createdAt()).isEqualTo(now);
        assertThat(instrument.updatedAt()).isEqualTo(now.plusSeconds(5));
        assertThat(Instrument.create(UUID.randomUUID(), UUID.randomUUID(), instrument.spec(), now)
                        .seedKey())
                .isNull();
    }
}
