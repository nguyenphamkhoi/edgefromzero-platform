package com.edgefromzero.journal.importing.domain;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/**
 * Reads an uploaded report (JRN-03 §3): at most {@link #MAX_BYTES} bytes and {@link #MAX_ROWS} data rows. The text is
 * decoded from its byte-order mark (MT5 saves its HTML reports as UTF-16LE with a mark), else as UTF-16LE when every
 * second byte is zero, else as UTF-8; the format is told from the content, never from the file name: an HTML document
 * ({@link Mt5HtmlReport}) or a delimited text whose first line is a header ({@link CsvReader}).
 */
public final class ReportReader {

    public static final int MAX_BYTES = 5 * 1024 * 1024;
    public static final int MAX_ROWS = 5_000;

    private ReportReader() {}

    public static ParsedReport read(byte[] content) {
        if (content.length > MAX_BYTES) {
            throw new ReportRejectedException(
                    ReportRejectedException.Reason.TOO_LARGE, "The file is larger than 5 MB; import it in parts.");
        }
        var text = decode(content);
        if (text.indexOf('\u0000') >= 0) {
            throw unknown();
        }
        if (Mt5HtmlReport.looksLikeHtml(text)) {
            return Mt5HtmlReport.parse(text, MAX_ROWS);
        }
        return csv(text);
    }

    private static ParsedReport csv(String text) {
        var records = CsvReader.read(text);
        if (records.isEmpty()) {
            throw unknown();
        }
        var columns = ReportColumns.of(records.get(0).fields());
        if (records.size() - 1 > MAX_ROWS) {
            throw new ReportRejectedException(
                    ReportRejectedException.Reason.TOO_LARGE,
                    "The file has more than " + MAX_ROWS + " rows; import it in parts.");
        }
        var rows = new ArrayList<ReportRow>();
        for (var record : records.subList(1, records.size())) {
            var row = columns.row(record.line(), record.fields());
            if (!row.blank()) {
                rows.add(row);
            }
        }
        return new ParsedReport(ImportFormat.CSV, null, rows);
    }

    static String decode(byte[] content) {
        if (startsWith(content, 0xEF, 0xBB, 0xBF)) {
            return decode(content, 3, StandardCharsets.UTF_8);
        }
        if (startsWith(content, 0xFF, 0xFE)) {
            return decode(content, 2, StandardCharsets.UTF_16LE);
        }
        if (startsWith(content, 0xFE, 0xFF)) {
            return decode(content, 2, StandardCharsets.UTF_16BE);
        }
        if (utf16LeWithoutMark(content)) {
            return decode(content, 0, StandardCharsets.UTF_16LE);
        }
        return decode(content, 0, StandardCharsets.UTF_8);
    }

    private static String decode(byte[] content, int offset, Charset charset) {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content, offset, content.length - offset))
                    .toString();
        } catch (CharacterCodingException e) {
            throw unknown();
        }
    }

    private static boolean startsWith(byte[] content, int... prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        for (var i = 0; i < prefix.length; i++) {
            if ((content[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    /** At least two characters and every odd byte of the first 64 is zero: ASCII text written as UTF-16LE. */
    private static boolean utf16LeWithoutMark(byte[] content) {
        var length = Math.min(content.length, 64) & ~1;
        if (length < 4) {
            return false;
        }
        for (var i = 0; i < length; i += 2) {
            if (content[i] == 0 || content[i + 1] != 0) {
                return false;
            }
        }
        return true;
    }

    private static ReportRejectedException unknown() {
        return new ReportRejectedException(
                ReportRejectedException.Reason.FORMAT_UNKNOWN,
                "The file is neither an MT5 HTML report nor a CSV with a header line.");
    }
}
