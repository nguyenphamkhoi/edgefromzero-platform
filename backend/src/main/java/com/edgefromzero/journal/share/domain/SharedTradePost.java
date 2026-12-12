package com.edgefromzero.journal.share.domain;

import com.edgefromzero.journal.setup.domain.Timeframe;
import com.edgefromzero.journal.trade.domain.Direction;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The post of a Shared trade (Phase 3 plan decisions 28 and 29, ADR 0032): the title and the body HTML the journal
 * renders once and the forum posts as-is. It holds the instrument symbol, the direction, the timeframe and Setup name when
 * set, the entry and exit days, the R-multiple when set, and the ticked texts; never a money amount, size, price,
 * account, broker, Mistake or Tag, because none of them is an input here. Every text is escaped and keeps its line
 * breaks; the caller passes the result through {@code HtmlSanitizer} with the forum policy.
 */
public final class SharedTradePost {

    /** The shortest and longest title of a forum Thread. */
    public static final int TITLE_MIN = 10;

    public static final int TITLE_MAX = 120;

    /** The most images a Shared trade carries (file images only). */
    public static final int MAX_IMAGES = 6;

    static final String PADDING = " trade review";

    private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n|\\r|\\n");

    private SharedTradePost() {}

    /**
     * The facts every post holds.
     *
     * @param timeframe null when the Trade has none
     * @param setupName null when the Trade has no Setup
     * @param exitDay the close day in the member's time zone
     * @param rMultiple null when the Trade has no R-multiple
     */
    public record Facts(
            String symbol,
            Direction direction,
            Timeframe timeframe,
            String setupName,
            LocalDate entryDay,
            LocalDate exitDay,
            BigDecimal rMultiple) {}

    /** A public image copy: its {@code /media/…} address and the stage it shows. */
    public record Image(String url, String alt) {}

    /** {@code <SYMBOL> <long|short>[ · <setup>][ · <±R.RR>R]}, padded to 10 characters, cut to 120. */
    public static String title(Facts facts) {
        var title = new StringBuilder(facts.symbol().strip())
                .append(' ')
                .append(facts.direction().name().toLowerCase(Locale.ROOT));
        if (facts.setupName() != null && !facts.setupName().isBlank()) {
            title.append(" · ").append(facts.setupName().strip());
        }
        if (facts.rMultiple() != null) {
            title.append(" · ").append(r(facts.rMultiple()));
        }
        var text = title.toString().replaceAll("\\s+", " ");
        if (text.codePointCount(0, text.length()) < TITLE_MIN) {
            text = text + PADDING;
        }
        if (text.codePointCount(0, text.length()) > TITLE_MAX) {
            text = text.substring(0, text.offsetByCodePoints(0, TITLE_MAX)).strip();
        }
        return text;
    }

    /**
     * The body before sanitizing: the facts as a list, then each ticked text that has content under its heading, in the
     * order of {@link ShareField}. {@code texts} holds one entry per paragraph field and one per confluence.
     */
    public static String body(Facts facts, Map<ShareField, List<String>> texts) {
        var html = new StringBuilder("<ul>");
        fact(html, "Instrument", facts.symbol());
        fact(html, "Direction", facts.direction() == Direction.LONG ? "Long" : "Short");
        if (facts.timeframe() != null) {
            fact(html, "Timeframe", facts.timeframe().name());
        }
        if (facts.setupName() != null && !facts.setupName().isBlank()) {
            fact(html, "Setup", facts.setupName());
        }
        fact(html, "Entry day", facts.entryDay().toString());
        fact(html, "Exit day", facts.exitDay().toString());
        if (facts.rMultiple() != null) {
            fact(html, "Result", r(facts.rMultiple()));
        }
        html.append("</ul>");
        for (var field : ShareField.values()) {
            var values = present(texts.get(field));
            if (values.isEmpty()) {
                continue;
            }
            html.append("<h3>").append(escape(field.heading())).append("</h3>");
            if (field == ShareField.CONFLUENCES) {
                html.append("<ul>");
                values.forEach(value -> html.append("<li>").append(text(value)).append("</li>"));
                html.append("</ul>");
            } else {
                values.forEach(value -> html.append("<p>").append(text(value)).append("</p>"));
            }
        }
        return html.toString();
    }

    /** The image elements appended to the posted body (not to the preview's). */
    public static String images(List<Image> images) {
        var html = new StringBuilder();
        for (var image : images) {
            html.append("<p><img src=\"")
                    .append(escape(image.url()))
                    .append("\" alt=\"")
                    .append(escape(image.alt()))
                    .append("\"></p>");
        }
        return html.toString();
    }

    /** {@code ±R.RR R}: two decimals, half up, a sign always. */
    static String r(BigDecimal value) {
        var rounded = value.setScale(2, RoundingMode.HALF_UP);
        return (rounded.signum() < 0 ? "" : "+") + rounded.toPlainString() + "R";
    }

    private static void fact(StringBuilder html, String label, String value) {
        html.append("<li><strong>")
                .append(label)
                .append(":</strong> ")
                .append(escape(value))
                .append("</li>");
    }

    private static List<String> present(List<String> values) {
        var present = new ArrayList<String>();
        if (values != null) {
            values.stream()
                    .filter(value -> value != null && !value.isBlank())
                    .map(String::strip)
                    .forEach(present::add);
        }
        return present;
    }

    /** Escaped, every line break kept as {@code <br>}. */
    private static String text(String value) {
        var lines = LINE_BREAK.split(value, -1);
        var html = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                html.append("<br>");
            }
            html.append(escape(lines[i]));
        }
        return html.toString();
    }

    static String escape(String value) {
        var escaped = new StringBuilder(value.length());
        for (var c : value.toCharArray()) {
            switch (c) {
                case '&' -> escaped.append("&amp;");
                case '<' -> escaped.append("&lt;");
                case '>' -> escaped.append("&gt;");
                case '"' -> escaped.append("&quot;");
                case '\'' -> escaped.append("&#39;");
                default -> escaped.append(c);
            }
        }
        return escaped.toString();
    }
}
