package com.edgefromzero.journal.trade.domain;

import com.edgefromzero.journal.money.domain.Decimals;
import java.math.BigDecimal;

/**
 * Reads the decimal strings of a Trade within the limits of their columns (JRN-02 §3): a price is greater than 0 with at
 * most the Instrument's digits ({@code NUMERIC(20,8)}); a size is greater than 0 with at most 4 decimals
 * ({@code NUMERIC(14,4)}); commission, swap and a typed exit result are signed with at most 4 decimals
 * ({@code NUMERIC(19,4)}). A broken rule is a {@link TradeRejectedException} naming the field.
 */
public final class TradeNumbers {

    private TradeNumbers() {}

    /** A required price. */
    public static BigDecimal price(String field, String raw, int digits) {
        var value = parse(field, raw, 12, 8);
        if (value.signum() <= 0) {
            throw new TradeRejectedException(field + " must be greater than 0.");
        }
        if (Math.max(value.stripTrailingZeros().scale(), 0) > digits) {
            throw new TradeRejectedException(field + " may have at most " + digits + " decimals for this instrument.");
        }
        return value;
    }

    /** A price that may be absent (null or blank). */
    public static BigDecimal optionalPrice(String field, String raw, int digits) {
        return blank(raw) ? null : price(field, raw, digits);
    }

    /** A required size in lots. */
    public static BigDecimal size(String field, String raw) {
        var value = parse(field, raw, 10, 4);
        if (value.signum() <= 0) {
            throw new TradeRejectedException(field + " must be greater than 0.");
        }
        return value;
    }

    /** A size that may be absent (null or blank). */
    public static BigDecimal optionalSize(String field, String raw) {
        return blank(raw) ? null : size(field, raw);
    }

    /**
     * An exit's size: its format is checked here, its sign by the Trade, since a size of 0 or less is
     * {@code 409 TRADE_EXITS_INVALID} (decision 9).
     */
    public static BigDecimal exitSize(String field, String raw) {
        return parse(field, raw, 10, 4);
    }

    /** A signed amount of money in the account currency; absent (null or blank) is 0. */
    public static BigDecimal money(String field, String raw) {
        return blank(raw) ? BigDecimal.ZERO : parse(field, raw, 15, 4);
    }

    /** A signed amount of money that may be absent (null or blank). */
    public static BigDecimal optionalMoney(String field, String raw) {
        return blank(raw) ? null : parse(field, raw, 15, 4);
    }

    private static boolean blank(String raw) {
        return raw == null || raw.isBlank();
    }

    private static BigDecimal parse(String field, String raw, int maxIntegerDigits, int maxDecimals) {
        try {
            return Decimals.parse(field, raw, maxIntegerDigits, maxDecimals);
        } catch (IllegalArgumentException e) {
            throw new TradeRejectedException(e.getMessage());
        }
    }
}
