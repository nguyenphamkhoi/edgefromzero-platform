package com.edgefromzero.journal.money.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class DecimalsTest {

    @ParameterizedTest
    @CsvSource({
        "10000.50, 10000.50",
        " 0.0001 , 0.0001",
        "-12.5, -12.5",
        "007, 7",
        "999999999999999.9999, 999999999999999.9999"
    })
    void parse_plainDecimalWithinTheColumn_isItsValue(String raw, String expected) {
        assertThat(Decimals.parse("value", raw, 15, 4)).isEqualByComparingTo(new BigDecimal(expected));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", "1e5", "1,5", "+1", ".5", "5.", "NaN"})
    void parse_notAPlainDecimal_isRefusedNamingTheField(String raw) {
        assertThatThrownBy(() -> Decimals.parse("startingBalance", raw, 15, 4))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("startingBalance must be a decimal number");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.00001", "1.12345"})
    void parse_tooManyDecimals_isRefused(String raw) {
        assertThatThrownBy(() -> Decimals.parse("value", raw, 15, 4)).hasMessage("value may have at most 4 decimals.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.50000", "2.000000000"})
    void parse_trailingZerosBeyondTheScale_areAccepted(String raw) {
        assertThat(Decimals.parse("value", raw, 15, 4)).isEqualByComparingTo(new BigDecimal(raw));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000000000", "1234567890123456.5"})
    void parse_tooManyIntegerDigits_isRefused(String raw) {
        assertThatThrownBy(() -> Decimals.parse("value", raw, 15, 4))
                .hasMessage("value may have at most 15 digits before the dot.");
    }

    @ParameterizedTest
    @CsvSource({"10000.0000, 10000", "0.01000000, 0.01", "0.00001, 0.00001", "0, 0", "0.0000, 0", "1.5, 1.5"})
    void format_storedValue_isPlainWithoutTrailingZeros(String stored, String expected) {
        assertThat(Decimals.format(new BigDecimal(stored))).isEqualTo(expected);
    }
}
