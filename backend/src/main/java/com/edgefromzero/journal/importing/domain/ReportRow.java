package com.edgefromzero.journal.importing.domain;

/**
 * One data row of the "Positions" table (or of a CSV) as text, by column name (JRN-03 §3): the first {@code Time} and
 * {@code Price} are the open, the second the close. {@code line} is the row's line in the file (1 = the first line).
 * A cell missing from a short row is null.
 */
public record ReportRow(
        int line,
        String openTime,
        String positionId,
        String symbol,
        String type,
        String volume,
        String openPrice,
        String stopLoss,
        String takeProfit,
        String closeTime,
        String closePrice,
        String commission,
        String swap,
        String profit) {

    /** True for a spacer or a totals row: neither a position nor an open time. */
    public boolean blank() {
        return isBlank(positionId) && isBlank(openTime);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
