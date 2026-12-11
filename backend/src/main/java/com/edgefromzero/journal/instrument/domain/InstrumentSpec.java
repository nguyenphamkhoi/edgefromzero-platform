package com.edgefromzero.journal.instrument.domain;

import com.edgefromzero.journal.money.domain.Decimals;
import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * The contract specification of an Instrument, checked (JRN-01 §3): the symbol 1–20 of {@code [A-Za-z0-9._-]}; contract
 * size and tick size greater than 0 with at most 8 decimals ({@code NUMERIC(20,8)}); tick value greater than 0 with at
 * most 4 decimals ({@code NUMERIC(19,4)}), in the account currency (Phase 3 plan, decision 8); digits 0–8; the quote
 * currency three upper-case letters.
 */
public record InstrumentSpec(
        String symbol,
        BigDecimal contractSize,
        BigDecimal tickSize,
        BigDecimal tickValue,
        int digits,
        String quoteCurrency) {

    public static final int SYMBOL_MAX = 20;
    public static final int DIGITS_MAX = 8;

    private static final Pattern SYMBOL = Pattern.compile("[A-Za-z0-9._-]{1,20}");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

    /** The checked fields; the first broken rule is an {@link InstrumentRejectedException}. */
    public static InstrumentSpec of(
            String symbol,
            String contractSize,
            String tickSize,
            String tickValue,
            Integer digits,
            String quoteCurrency) {
        return new InstrumentSpec(
                symbol(symbol),
                positive("contractSize", contractSize, 12, 8),
                positive("tickSize", tickSize, 12, 8),
                positive("tickValue", tickValue, 15, 4),
                digits(digits),
                currency(quoteCurrency));
    }

    private static String symbol(String raw) {
        var symbol = raw == null ? "" : raw.strip();
        if (!SYMBOL.matcher(symbol).matches()) {
            throw new InstrumentRejectedException(
                    "symbol must be 1 to 20 letters, digits, dots, underscores or dashes.");
        }
        return symbol;
    }

    private static BigDecimal positive(String field, String raw, int maxIntegerDigits, int maxDecimals) {
        BigDecimal value;
        try {
            value = Decimals.parse(field, raw, maxIntegerDigits, maxDecimals);
        } catch (IllegalArgumentException e) {
            throw new InstrumentRejectedException(e.getMessage());
        }
        if (value.signum() <= 0) {
            throw new InstrumentRejectedException(field + " must be greater than 0.");
        }
        return value;
    }

    private static int digits(Integer raw) {
        if (raw == null || raw < 0 || raw > DIGITS_MAX) {
            throw new InstrumentRejectedException("digits must be 0 to 8.");
        }
        return raw;
    }

    private static String currency(String raw) {
        if (raw == null || !CURRENCY.matcher(raw).matches()) {
            throw new InstrumentRejectedException("quoteCurrency must be three upper-case letters, such as USD.");
        }
        return raw;
    }
}
