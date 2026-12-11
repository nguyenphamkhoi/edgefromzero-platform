package com.edgefromzero.journal.importing.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

/**
 * Reads an MT5 history report saved as HTML (ADR 0024, decision 13) with jsoup, only for its text: nothing is rendered
 * and no URL is fetched. The "Positions" section is the rows after the row whose only text is {@code Positions}: the
 * first row with text is the header, the next rows are positions until the next heading row (a row with a {@code th}
 * cell, or a single cell of text without a digit, such as "Orders"). Cells spanning several columns ({@code colspan})
 * fill each of them, in the header and in the rows alike, so hidden alignment cells never shift a column. The login
 * number is the leading digits of the cell after the cell "Account:".
 */
public final class Mt5HtmlReport {

    private static final Pattern LOGIN = Pattern.compile("^(\\d{1,20})\\b.*", Pattern.DOTALL);
    private static final Pattern DIGIT = Pattern.compile(".*\\d.*", Pattern.DOTALL);
    private static final int MAX_COLSPAN = 64;

    private Mt5HtmlReport() {}

    /** True when {@code text} looks like an HTML document: its first character other than white space is {@code <}. */
    public static boolean looksLikeHtml(String text) {
        return text.stripLeading().startsWith("<");
    }

    /** The positions and login of the report; at most {@code maxRows} data rows. */
    public static ParsedReport parse(String html, int maxRows) {
        var parser = Parser.htmlParser().setTrackPosition(true);
        Document document = Jsoup.parse(html, "", parser);
        var rows = document.select("tr");
        var heading = -1;
        for (var i = 0; i < rows.size(); i++) {
            var texts = texts(rows.get(i)).stream()
                    .filter(text -> !text.isEmpty())
                    .distinct()
                    .toList();
            if (texts.size() == 1 && texts.get(0).equalsIgnoreCase("Positions")) {
                heading = i;
                break;
            }
        }
        if (heading < 0) {
            throw new ReportRejectedException(
                    ReportRejectedException.Reason.FORMAT_UNKNOWN,
                    "The HTML file has no \"Positions\" table; save the MT5 history report as HTML.");
        }
        ReportColumns columns = null;
        var data = new ArrayList<ReportRow>();
        for (var i = heading + 1; i < rows.size(); i++) {
            var row = rows.get(i);
            var cells = texts(row);
            if (cells.stream().allMatch(String::isEmpty)) {
                continue;
            }
            if (columns == null) {
                columns = ReportColumns.of(cells);
                continue;
            }
            if (heading(row, cells)) {
                break;
            }
            var parsed = columns.row(line(row), cells);
            if (parsed.blank()) {
                continue;
            }
            if (data.size() == maxRows) {
                throw new ReportRejectedException(
                        ReportRejectedException.Reason.TOO_LARGE,
                        "The report has more than " + maxRows + " positions; import it in parts.");
            }
            data.add(parsed);
        }
        if (columns == null) {
            throw new ReportRejectedException(
                    ReportRejectedException.Reason.LAYOUT_UNKNOWN, "The \"Positions\" table has no header row.");
        }
        return new ParsedReport(ImportFormat.MT5_HTML, login(document), data);
    }

    /** The text of each column of the row: a cell with {@code colspan="n"} gives its text to each of its n columns. */
    private static List<String> texts(Element row) {
        var texts = new ArrayList<String>();
        for (var cell : row.children()) {
            if (!cell.normalName().equals("td") && !cell.normalName().equals("th")) {
                continue;
            }
            var text = cell.text().replace(' ', ' ').strip();
            var span = colspan(cell);
            for (var i = 0; i < span; i++) {
                texts.add(text);
            }
        }
        return texts;
    }

    private static int colspan(Element cell) {
        try {
            var span = Integer.parseInt(cell.attr("colspan").strip());
            return Math.max(1, Math.min(span, MAX_COLSPAN));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private static boolean heading(Element row, List<String> cells) {
        if (row.children().stream().anyMatch(cell -> cell.normalName().equals("th"))) {
            return true;
        }
        var distinct = cells.stream().filter(text -> !text.isEmpty()).distinct().toList();
        return distinct.size() == 1 && !DIGIT.matcher(distinct.get(0)).matches();
    }

    private static int line(Element row) {
        var start = row.sourceRange().start();
        return start.isTracked() ? start.lineNumber() : 0;
    }

    private static String login(Document document) {
        for (var cell : document.select("td, th")) {
            if (!cell.text().strip().equalsIgnoreCase("Account:")) {
                continue;
            }
            var next = cell.nextElementSibling();
            while (next != null && next.text().isBlank()) {
                next = next.nextElementSibling();
            }
            if (next == null) {
                return null;
            }
            var matcher = LOGIN.matcher(next.text().strip());
            return matcher.matches() ? matcher.group(1) : null;
        }
        return null;
    }
}
