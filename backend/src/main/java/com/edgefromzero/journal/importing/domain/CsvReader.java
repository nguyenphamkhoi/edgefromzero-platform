package com.edgefromzero.journal.importing.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * The journal's own RFC 4180 reader (decision 13): records separated by CRLF or LF, fields by the delimiter found in the
 * header line ({@code ,}, {@code ;} or a tab: the one that occurs most often outside quotes, a tab before {@code ;}
 * before {@code ,} on a tie), a field in double quotes may hold the delimiter, a line break and a doubled quote. Blank
 * lines are skipped. An unterminated quote is a {@link ReportRejectedException} ({@code FORMAT_UNKNOWN}).
 */
public final class CsvReader {

    /** One record with the line it starts on (1 = the first line of the file). */
    public record Record(int line, List<String> fields) {}

    private static final char QUOTE = '"';
    private static final char[] DELIMITERS = {'\t', ';', ','};

    private CsvReader() {}

    /** The records of {@code text}, the header first; none for a text without a delimiter in its first line. */
    public static List<Record> read(String text) {
        var delimiter = delimiter(firstLine(text));
        if (delimiter == 0) {
            throw new ReportRejectedException(
                    ReportRejectedException.Reason.FORMAT_UNKNOWN,
                    "The file is neither an MT5 HTML report nor a CSV with a header line.");
        }
        var records = new ArrayList<Record>();
        var fields = new ArrayList<String>();
        var field = new StringBuilder();
        var line = 1;
        var recordLine = 1;
        var quoted = false;
        var fieldTouched = false; // the current field has had a character or an opening quote
        var recordOpen = false; // the current record has had a delimiter or a character
        var i = 0;
        while (i < text.length()) {
            var c = text.charAt(i);
            if (quoted) {
                if (c == QUOTE) {
                    if (i + 1 < text.length() && text.charAt(i + 1) == QUOTE) {
                        field.append(QUOTE);
                        i += 2;
                        continue;
                    }
                    quoted = false;
                } else {
                    if (c == '\n') {
                        line++;
                    }
                    field.append(c);
                }
                i++;
                continue;
            }
            if (c == QUOTE && !fieldTouched) {
                quoted = true;
                fieldTouched = true;
                recordOpen = true;
            } else if (c == delimiter) {
                fields.add(field.toString());
                field.setLength(0);
                fieldTouched = false;
                recordOpen = true;
            } else if (c == '\r' || c == '\n') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                end(records, fields, field, recordOpen, recordLine);
                fields = new ArrayList<>();
                fieldTouched = false;
                recordOpen = false;
                line++;
                recordLine = line;
            } else {
                field.append(c);
                fieldTouched = true;
                recordOpen = true;
            }
            i++;
        }
        if (quoted) {
            throw new ReportRejectedException(
                    ReportRejectedException.Reason.FORMAT_UNKNOWN,
                    "The CSV has a quoted field that never ends (from line " + recordLine + ").");
        }
        end(records, fields, field, recordOpen, recordLine);
        return records;
    }

    private static void end(
            List<Record> records, List<String> fields, StringBuilder field, boolean open, int recordLine) {
        if (open) {
            fields.add(field.toString());
        }
        field.setLength(0);
        if (fields.stream().anyMatch(value -> !value.isBlank())) {
            records.add(new Record(recordLine, List.copyOf(fields)));
        }
    }

    private static String firstLine(String text) {
        for (var line : text.split("\\R")) {
            if (!line.isBlank()) {
                return line;
            }
        }
        return "";
    }

    /** The delimiter of the header line, or 0 when it holds none. */
    static char delimiter(String header) {
        var best = (char) 0;
        var bestCount = 0;
        for (var candidate : DELIMITERS) {
            var count = 0;
            var quoted = false;
            for (var c : header.toCharArray()) {
                if (c == QUOTE) {
                    quoted = !quoted;
                } else if (c == candidate && !quoted) {
                    count++;
                }
            }
            if (count > bestCount) {
                best = candidate;
                bestCount = count;
            }
        }
        return best;
    }
}
