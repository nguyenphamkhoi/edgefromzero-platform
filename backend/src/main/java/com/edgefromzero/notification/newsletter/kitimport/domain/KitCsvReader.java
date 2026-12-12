package com.edgefromzero.notification.newsletter.kitimport.domain;

import com.edgefromzero.notification.newsletter.kitimport.domain.KitImportRejectedException.Reason;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The notification module's own small RFC 4180 reader (Phase 4 plan, decision 16; the journal keeps its own): UTF-8
 * with an optional byte order mark, records separated by CRLF or LF, fields by the delimiter of the header line
 * ({@code ;} when it occurs more often than {@code ,} outside quotes, else {@code ,}); a field in double quotes may hold
 * the delimiter, a line break and a doubled quote. Blank lines are skipped. Pure: no Spring, no I/O.
 */
public final class KitCsvReader {

    /** One record with the line it starts on (1 = the first line of the file). */
    public record Record(int line, List<String> fields) {}

    private static final char QUOTE = '"';
    private static final char BOM = '﻿';

    private KitCsvReader() {}

    /**
     * The records of the file, the header first. Refused as {@link Reason#INVALID}: not UTF-8 text, a NUL character
     * (a binary file), no record at all, a quoted field that never ends.
     */
    public static List<Record> read(byte[] content) {
        var text = decode(content);
        if (!text.isEmpty() && text.charAt(0) == BOM) {
            text = text.substring(1);
        }
        if (text.indexOf('\0') >= 0) {
            throw notCsv();
        }
        var records = parse(text, delimiter(text));
        if (records.isEmpty()) {
            throw new KitImportRejectedException(Reason.INVALID, "The file is empty; export the subscribers as CSV.");
        }
        return records;
    }

    private static String decode(byte[] content) {
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
        } catch (CharacterCodingException e) {
            throw notCsv();
        }
    }

    private static List<Record> parse(String text, char delimiter) {
        var records = new ArrayList<Record>();
        var fields = new ArrayList<String>();
        var field = new StringBuilder();
        var line = 1;
        var recordLine = 1;
        var quoted = false;
        var fieldStarted = false;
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
            } else if (c == QUOTE && !fieldStarted) {
                quoted = true;
                fieldStarted = true;
            } else if (c == delimiter) {
                fields.add(field.toString());
                field.setLength(0);
                fieldStarted = false;
            } else if (c == '\r' || c == '\n') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                fields.add(field.toString());
                end(records, fields, recordLine);
                fields = new ArrayList<>();
                field.setLength(0);
                fieldStarted = false;
                line++;
                recordLine = line;
            } else {
                field.append(c);
                fieldStarted = true;
            }
            i++;
        }
        if (quoted) {
            throw new KitImportRejectedException(
                    Reason.INVALID, "The file has a quoted field that never ends (from line " + recordLine + ").");
        }
        fields.add(field.toString());
        end(records, fields, recordLine);
        return records;
    }

    private static void end(List<Record> records, List<String> fields, int recordLine) {
        if (fields.stream().anyMatch(value -> !value.isBlank())) {
            records.add(new Record(recordLine, List.copyOf(fields)));
        }
    }

    /** {@code ;} when the first non-blank line holds more of it than of {@code ,} outside quotes, else {@code ,}. */
    static char delimiter(String text) {
        var header = "";
        for (var candidate : text.split("\\R")) {
            if (!candidate.isBlank()) {
                header = candidate;
                break;
            }
        }
        var commas = 0;
        var semicolons = 0;
        var quoted = false;
        for (var c : header.toCharArray()) {
            if (c == QUOTE) {
                quoted = !quoted;
            } else if (!quoted && c == ',') {
                commas++;
            } else if (!quoted && c == ';') {
                semicolons++;
            }
        }
        return semicolons > commas ? ';' : ',';
    }

    private static KitImportRejectedException notCsv() {
        return new KitImportRejectedException(Reason.INVALID, "The file is not a CSV text file (UTF-8).");
    }
}
