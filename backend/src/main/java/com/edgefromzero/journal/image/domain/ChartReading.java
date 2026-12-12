package com.edgefromzero.journal.image.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * What a chart reader found on a screenshot (JRN-07, ADR 0019): each field is null when nothing was read. The symbol is
 * the member's own Instrument symbol, the timeframe one of the Trade timeframes ({@code M1} … {@code MN1}), the
 * direction {@code LONG} or {@code SHORT}, and the time as the chart shows it (the trading account's server time). Never
 * stored and never written into a Trade or a Plan by the server.
 */
public record ChartReading(
        ReadField<String> symbol,
        ReadField<String> timeframe,
        ReadField<String> direction,
        ReadField<BigDecimal> entry,
        ReadField<BigDecimal> stopLoss,
        ReadField<BigDecimal> takeProfit,
        ReadField<LocalDateTime> time) {

    /** Nothing read: the answer of a reader that is off, timed out or found no text. */
    public static final ChartReading EMPTY = new ChartReading(null, null, null, null, null, null, null);

    public boolean isEmpty() {
        return symbol == null
                && timeframe == null
                && direction == null
                && entry == null
                && stopLoss == null
                && takeProfit == null
                && time == null;
    }
}
