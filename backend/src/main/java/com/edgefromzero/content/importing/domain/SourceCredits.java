package com.edgefromzero.content.importing.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/**
 * The content rule "no source credits" in the import (decision 24 of the Phase 4 plan): a line of the body that opens
 * with {@code Source:}, {@code Sources:}, {@code Credit:}, {@code Credits:}, {@code References}, {@code Via:} or the words
 * "adapted from" makes the post a Draft, with the line in its reasons; "according to" and "based on" are warnings only.
 * A line is the text of a paragraph, list item, heading, table cell or quote, split at its line breaks; code blocks are
 * not read. The import never edits the text.
 */
public final class SourceCredits {

    private static final Pattern CREDIT = Pattern.compile(
            "^(?:(?:sources?|credits?|via)\\s*:|references\\b|adapted from\\b)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SOFT = Pattern.compile("\\b(according to|based on)\\b", Pattern.CASE_INSENSITIVE);
    private static final String LINE_BREAK = " ";
    private static final int MAX_QUOTED = 120;

    private SourceCredits() {}

    /** The credit lines that make the post a Draft, and the warnings for the softer phrases. */
    public record Scan(List<String> creditLines, List<String> warnings) {

        public Scan {
            creditLines = List.copyOf(creditLines);
            warnings = List.copyOf(warnings);
        }

        public boolean drafts() {
            return !creditLines.isEmpty();
        }
    }

    public static Scan scan(String bodyHtml) {
        var body = Jsoup.parseBodyFragment(bodyHtml == null ? "" : bodyHtml).body();
        body.select("pre, code").remove();
        body.select("br").forEach(br -> br.after(LINE_BREAK));
        var credits = new ArrayList<String>();
        var soft = new ArrayList<String>();
        for (Element block : body.select("p, li, h2, h3, h4, td, th, blockquote, div")) {
            if (!block.select("p, li, h2, h3, h4, td, th, blockquote, div").stream()
                    .allMatch(inner -> inner == block)) {
                continue; // read at the innermost block only
            }
            for (var raw : block.text().split(LINE_BREAK)) {
                var line = raw.strip();
                if (line.isEmpty()) {
                    continue;
                }
                if (CREDIT.matcher(line).find()) {
                    credits.add(
                            "A source credit makes this post a Draft (no source credits): \"" + quoted(line) + "\"");
                }
                var phrase = SOFT.matcher(line);
                if (phrase.find()) {
                    var words = phrase.group(1).toLowerCase(Locale.ROOT);
                    soft.add("The body says \"" + words + "\"; check that it is not a source credit: \"" + quoted(line)
                            + "\"");
                }
            }
        }
        return new Scan(credits, soft);
    }

    private static String quoted(String line) {
        return line.length() <= MAX_QUOTED ? line : line.substring(0, MAX_QUOTED) + "…";
    }
}
