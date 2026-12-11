package com.edgefromzero.journal.money.domain;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * Money, prices and sizes of the journal travel as JSON strings of decimals and are held as {@link BigDecimal}, never as
 * floating point (CODING_RULES). This reads such a string within the limits of its column ({@code NUMERIC(p, s)}: at
 * most {@code s} decimals and {@code p - s} integer digits) and writes one back without trailing zeros.
 */
public final class Decimals {

    private static final Pattern PLAIN = Pattern.compile("-?\\d+(\\.\\d+)?");

    private Decimals() {}

    /**
     * The value of {@code raw} (plain notation, an optional minus sign, a dot as decimal separator); {@code null}, an
     * exponent, too many decimals or too many integer digits is an {@link IllegalArgumentException} naming
     * {@code field}.
     */
    public static BigDecimal parse(String field, String raw, int maxIntegerDigits, int maxDecimals) {
        var text = raw == null ? "" : raw.strip();
        if (!PLAIN.matcher(text).matches()) {
            throw new IllegalArgumentException(field + " must be a decimal number such as 1250.50.");
        }
        var value = new BigDecimal(text);
        if (Math.max(value.stripTrailingZeros().scale(), 0) > maxDecimals) {
            throw new IllegalArgumentException(field + " may have at most " + maxDecimals + " decimals.");
        }
        if (value.precision() - value.scale() > maxIntegerDigits) {
            throw new IllegalArgumentException(
                    field + " may have at most " + maxIntegerDigits + " digits before the dot.");
        }
        return value;
    }

    /** The value without trailing zeros in plain notation: {@code 10000.0000} is {@code 10000}, {@code 0.0100} is {@code 0.01}. */
    public static String format(BigDecimal value) {
        var stripped = value.stripTrailingZeros();
        return (stripped.scale() < 0 ? stripped.setScale(0) : stripped).toPlainString();
    }
}
