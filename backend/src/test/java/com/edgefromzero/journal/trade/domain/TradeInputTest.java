package com.edgefromzero.journal.trade.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The field rules of JRN-02 §3: prices, sizes, money and Tags. */
class TradeInputTest {

    @Test
    void price_withinTheInstrumentsDigits_isRead() {
        assertThat(TradeNumbers.price("entryPrice", "2000.12", 2)).isEqualByComparingTo("2000.12");
        assertThat(TradeNumbers.price("entryPrice", "2000.1200", 2)).isEqualByComparingTo("2000.12");
    }

    @Test
    void price_withMoreDecimalsThanTheInstrument_isRejected() {
        assertThatThrownBy(() -> TradeNumbers.price("entryPrice", "2000.123", 2))
                .isInstanceOf(TradeRejectedException.class)
                .hasMessageContaining("2 decimals");
    }

    @Test
    void price_zeroNegativeOrMalformed_isRejected() {
        assertThatThrownBy(() -> TradeNumbers.price("p", "0", 2)).isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() -> TradeNumbers.price("p", "-1", 2)).isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() -> TradeNumbers.price("p", "1e3", 2)).isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() -> TradeNumbers.price("p", null, 2)).isInstanceOf(TradeRejectedException.class);
    }

    @Test
    void optionalValues_blank_areAbsent() {
        assertThat(TradeNumbers.optionalPrice("p", " ", 2)).isNull();
        assertThat(TradeNumbers.optionalSize("s", null)).isNull();
        assertThat(TradeNumbers.optionalMoney("m", "")).isNull();
        assertThat(TradeNumbers.money("m", null)).isZero();
    }

    @Test
    void size_withFourDecimals_isReadAndWithFive_isRejected() {
        assertThat(TradeNumbers.size("size", "0.0001")).isEqualByComparingTo("0.0001");
        assertThatThrownBy(() -> TradeNumbers.size("size", "0.00001")).isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() -> TradeNumbers.size("size", "0")).isInstanceOf(TradeRejectedException.class);
    }

    @Test
    void exitSize_negative_isReadForTheTradeToRefuse() {
        assertThat(TradeNumbers.exitSize("exits.size", "-1")).isEqualByComparingTo("-1");
    }

    @Test
    void money_isSignedWithFourDecimals() {
        assertThat(TradeNumbers.money("commission", "-3.5")).isEqualByComparingTo("-3.5");
        assertThatThrownBy(() -> TradeNumbers.money("commission", "1.00001"))
                .isInstanceOf(TradeRejectedException.class);
    }

    @Test
    void tags_areTrimmedLowerCasedDeduplicatedAndSorted() {
        assertThat(Tags.of(List.of(" London ", "breakout", "london", "a-1")))
                .containsExactly("a-1", "breakout", "london");
        assertThat(Tags.of(null)).isEmpty();
    }

    @Test
    void tags_malformedOrMoreThanTen_areRejected() {
        assertThatThrownBy(() -> Tags.of(List.of("no spaces"))).isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() -> Tags.of(List.of("x".repeat(31)))).isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() -> Tags.of(List.of(""))).isInstanceOf(TradeRejectedException.class);
        var eleven = new ArrayList<String>();
        for (var i = 0; i < 11; i++) {
            eleven.add("t" + i);
        }
        assertThatThrownBy(() -> Tags.of(eleven)).isInstanceOf(TradeRejectedException.class);
        assertThat(Tags.of(eleven.subList(0, 10))).hasSize(10);
    }
}
