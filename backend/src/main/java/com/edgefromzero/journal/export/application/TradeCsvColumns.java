package com.edgefromzero.journal.export.application;

import com.edgefromzero.journal.money.domain.Decimals;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The columns of the CSV export, in order (JRN-14, decision 31), and the text of each cell: times ISO-8601 with the
 * Member's offset, numbers plain with {@code .} as the decimal point and no trailing zeros, lists joined by {@code "; "},
 * Exits as {@code time@price×size}, checklist answers as {@code text=answer}, Mistakes as {@code name (cost R)}. The
 * formula guard and the quoting are {@code CsvWriter}'s.
 */
public final class TradeCsvColumns {

    /** The joiner of every list in one cell. */
    static final String LIST_SEPARATOR = "; ";

    /** The header row. */
    public static final List<String> HEADER = List.of(
            "id",
            "account",
            "account_currency",
            "instrument",
            "direction",
            "status",
            "timeframe",
            "setup",
            "planned_entry",
            "planned_sl",
            "planned_tp",
            "planned_size",
            "entry_time",
            "entry_price",
            "size",
            "initial_sl",
            "initial_tp",
            "final_sl",
            "final_tp",
            "exits",
            "close_time",
            "commission",
            "swap",
            "gross_result",
            "net_result",
            "initial_risk",
            "r_multiple",
            "duration_seconds",
            "source",
            "position_id",
            "tags",
            "rule_flags",
            "thesis",
            "confluences",
            "htf_context",
            "rationale",
            "invalidation",
            "confidence",
            "emotions_before",
            "emotion_before_intensity",
            "checklist",
            "plan_followed",
            "mistakes",
            "emotions_after",
            "emotion_after_intensity",
            "went_well",
            "lesson",
            "lesson_post_id",
            "image_count");

    private TradeCsvColumns() {}

    /** The cells of {@code row}, one per {@link #HEADER} column, with times in {@code zone}. */
    public static List<String> cells(TradeCsvRow row, ZoneId zone) {
        var cells = new ArrayList<String>(HEADER.size());
        cells.add(row.id().toString());
        cells.add(row.account());
        cells.add(row.accountCurrency());
        cells.add(row.instrument());
        cells.add(row.direction());
        cells.add(row.status());
        cells.add(row.timeframe());
        cells.add(row.setup());
        cells.add(number(row.plannedEntry()));
        cells.add(number(row.plannedSl()));
        cells.add(number(row.plannedTp()));
        cells.add(number(row.plannedSize()));
        cells.add(time(row.openedAt(), zone));
        cells.add(number(row.entryPrice()));
        cells.add(number(row.size()));
        cells.add(number(row.initialSl()));
        cells.add(number(row.initialTp()));
        cells.add(number(row.finalSl()));
        cells.add(number(row.finalTp()));
        cells.add(joined(
                row.exits(),
                exit -> time(exit.exitedAt(), zone) + "@" + number(exit.price()) + "×" + number(exit.size())));
        cells.add(time(row.closedAt(), zone));
        cells.add(number(row.commission()));
        cells.add(number(row.swap()));
        cells.add(number(row.grossResult()));
        cells.add(number(row.netResult()));
        cells.add(number(row.initialRisk()));
        cells.add(number(row.rMultiple()));
        cells.add(duration(row.openedAt(), row.closedAt()));
        cells.add(row.source());
        cells.add(row.positionId());
        cells.add(joined(row.tags(), Function.identity()));
        cells.add(joined(row.ruleFlags(), Function.identity()));
        cells.add(row.thesis());
        cells.add(joined(row.confluences(), Function.identity()));
        cells.add(row.htfContext());
        cells.add(row.rationale());
        cells.add(row.invalidation());
        cells.add(integer(row.confidence()));
        cells.add(joined(row.emotionsBefore(), Function.identity()));
        cells.add(integer(row.emotionBeforeIntensity()));
        cells.add(joined(row.checklist(), answer -> answer.text() + "=" + answer.answer()));
        cells.add(row.planFollowed());
        cells.add(joined(
                row.mistakes(),
                mistake -> mistake.costR() == null
                        ? mistake.name()
                        : mistake.name() + " (" + number(mistake.costR()) + " R)"));
        cells.add(joined(row.emotionsAfter(), Function.identity()));
        cells.add(integer(row.emotionAfterIntensity()));
        cells.add(row.wentWell());
        cells.add(row.lesson());
        cells.add(row.lessonPostId() == null ? null : row.lessonPostId().toString());
        cells.add(Integer.toString(row.imageCount()));
        return cells;
    }

    private static String number(BigDecimal value) {
        return value == null ? null : Decimals.format(value);
    }

    private static String integer(Integer value) {
        return value == null ? null : value.toString();
    }

    private static String time(Instant instant, ZoneId zone) {
        return instant == null ? null : DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instant.atZone(zone));
    }

    private static String duration(Instant openedAt, Instant closedAt) {
        return openedAt == null || closedAt == null
                ? null
                : Long.toString(Duration.between(openedAt, closedAt).toSeconds());
    }

    private static <T> String joined(List<T> values, Function<T, String> text) {
        return values == null || values.isEmpty()
                ? null
                : String.join(LIST_SEPARATOR, values.stream().map(text).toList());
    }
}
