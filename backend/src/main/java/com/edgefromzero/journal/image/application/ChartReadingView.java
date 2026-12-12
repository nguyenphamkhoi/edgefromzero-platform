package com.edgefromzero.journal.image.application;

import com.edgefromzero.journal.image.domain.ChartReading;
import com.edgefromzero.journal.image.domain.ReadField;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.function.Function;

/**
 * The answer of {@code POST /images/{id}/reading} (JRN-07): the fields read, each absent when nothing was read. Prices
 * are decimal strings, {@code time} an ISO instant (the chart's server time with the trading account's offset). Never
 * stored.
 */
public record ChartReadingView(ChartReadingFields fields) {

    /** One value read: as text, how sure (0.0–1.0), and the text it came from. */
    public record ChartReadValue(String value, double confidence, String sourceText) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ChartReadingFields(
            ChartReadValue symbol,
            ChartReadValue timeframe,
            ChartReadValue direction,
            ChartReadValue entry,
            ChartReadValue stopLoss,
            ChartReadValue takeProfit,
            ChartReadValue time) {}

    static ChartReadingView of(ChartReading reading, int serverOffsetMinutes) {
        var offset = ZoneOffset.ofTotalSeconds(serverOffsetMinutes * 60);
        Function<LocalDateTime, String> instant =
                local -> local.toInstant(offset).toString();
        Function<BigDecimal, String> decimal = BigDecimal::toPlainString;
        return new ChartReadingView(new ChartReadingFields(
                value(reading.symbol(), Function.identity()),
                value(reading.timeframe(), Function.identity()),
                value(reading.direction(), Function.identity()),
                value(reading.entry(), decimal),
                value(reading.stopLoss(), decimal),
                value(reading.takeProfit(), decimal),
                value(reading.time(), instant)));
    }

    private static <T> ChartReadValue value(ReadField<T> field, Function<T, String> text) {
        return field == null
                ? null
                : new ChartReadValue(text.apply(field.value()), field.confidence(), field.sourceText());
    }
}
