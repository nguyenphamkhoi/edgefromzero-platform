package com.edgefromzero.journal.export.domain;

import java.io.IOException;
import java.io.Writer;
import java.util.List;

/**
 * Writes CSV as RFC 4180 describes it (JRN-14, decision 31): fields separated by a comma, records ended by CRLF, a field
 * holding a comma, a double quote or a line break enclosed in double quotes with each quote doubled. Every cell passes
 * the formula guard first: a cell a spreadsheet would read as a formula (starting with {@code =}, {@code +}, {@code -},
 * {@code @}, a tab or a carriage return) gets a leading {@code '}, numbers included, so the file holds plain values
 * only (CSV injection). A {@code null} cell is empty.
 */
public final class CsvWriter {

    /** The byte order mark, so spreadsheets read the file as UTF-8. */
    public static final char BOM = '﻿';

    private static final String CRLF = "\r\n";

    private final Writer out;

    public CsvWriter(Writer out) {
        this.out = out;
    }

    /** The byte order mark; written once, before the first row. */
    public void bom() throws IOException {
        out.write(BOM);
    }

    /** One record: the cells guarded and quoted, then CRLF. */
    public void row(List<String> cells) throws IOException {
        for (var i = 0; i < cells.size(); i++) {
            if (i > 0) {
                out.write(',');
            }
            out.write(cell(cells.get(i)));
        }
        out.write(CRLF);
    }

    public void flush() throws IOException {
        out.flush();
    }

    /** The text of one cell as written: guarded, then quoted when it holds a comma, a quote or a line break. */
    public static String cell(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        var guarded = guard(value);
        if (guarded.indexOf(',') < 0
                && guarded.indexOf('"') < 0
                && guarded.indexOf('\n') < 0
                && guarded.indexOf('\r') < 0) {
            return guarded;
        }
        return '"' + guarded.replace("\"", "\"\"") + '"';
    }

    /** {@code value} with a leading {@code '} when its first character would start a formula. */
    static String guard(String value) {
        return switch (value.charAt(0)) {
            case '=', '+', '-', '@', '\t', '\r' -> "'" + value;
            default -> value;
        };
    }
}
