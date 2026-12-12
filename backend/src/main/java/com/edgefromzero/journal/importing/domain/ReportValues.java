package com.edgefromzero.journal.importing.domain;

import com.edgefromzero.journal.trade.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;

/**
 * Reads the text cells of a report row (JRN-03 §3); a cell it cannot read is a {@link RowRefusedException} naming the
 * column. Times are MT5's {@code yyyy.MM.dd HH:mm[:ss]} (also with {@code -} between the date's parts) in the broker's
 * server time, converted to UTC with the account's offset: 10:00 with an offset of +120 minutes is 08:00Z. Numbers drop
 * MT5's space thousands separators ({@code 1 234.56}) before the trade's own checks read them.
 */
public final class ReportValues {

    private static final List<DateTimeFormatter> TIMES = List.of(
            formatter("uuuu.MM.dd HH:mm:ss"),
            formatter("uuuu.MM.dd HH:mm"),
            formatter("uuuu-MM-dd HH:mm:ss"),
            formatter("uuuu-MM-dd HH:mm"));
    private static final int POSITION_MAX = 64;

    private ReportValues() {}

    /** The position id: required, at most 64 characters, as written. */
    public static String positionId(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new RowRefusedException("The row has no position id.");
        }
        var id = raw.strip();
        if (id.length() > POSITION_MAX || id.chars().anyMatch(Character::isISOControl)) {
            throw new RowRefusedException("The position id is not valid.");
        }
        return id;
    }

    /** {@code buy} → {@code LONG}, {@code sell} → {@code SHORT} (case ignored); anything else is refused. */
    public static Direction direction(String type) {
        var value = type == null ? "" : type.strip().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "buy" -> Direction.LONG;
            case "sell" -> Direction.SHORT;
            default ->
                throw new RowRefusedException(
                        "Type \"" + shorten(type) + "\" is not buy or sell; only buy and sell positions are imported.");
        };
    }

    /** A required time in server time, converted to UTC with {@code offsetMinutes}. */
    public static Instant time(String column, String raw, int offsetMinutes) {
        if (raw == null || raw.isBlank()) {
            throw new RowRefusedException(column + " is empty.");
        }
        var text = raw.strip();
        for (var format : TIMES) {
            try {
                return LocalDateTime.parse(text, format).toInstant(ZoneOffset.ofTotalSeconds(offsetMinutes * 60));
            } catch (DateTimeParseException ignored) {
                // the next format
            }
        }
        throw new RowRefusedException(column + " \"" + shorten(raw) + "\" is not a time like 2026.12.01 10:00:00.");
    }

    /** The number without separators, for the trade's checks; null for an empty cell. */
    public static String number(String raw) {
        if (raw == null) {
            return null;
        }
        var text = raw.replaceAll("[\\s\\u00A0\\u202F]+", "");
        return text.isEmpty() ? null : text;
    }

    /** A stop loss or take profit: an empty cell or 0 is none (null). */
    public static String level(String raw) {
        var text = number(raw);
        if (text == null) {
            return null;
        }
        try {
            return new BigDecimal(text).signum() == 0 ? null : text;
        } catch (NumberFormatException e) {
            return text; // the trade's check names the column
        }
    }

    private static DateTimeFormatter formatter(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    }

    private static String shorten(String raw) {
        var text = raw == null ? "" : raw.strip();
        return text.length() > 30 ? text.substring(0, 30) + "…" : text;
    }
}
