package com.edgefromzero.journal.importing.domain;

import java.util.List;

/**
 * What a report holds: its format, the login number of the report's "Account:" line (null when it has none; a CSV has
 * none) and its data rows in file order. The login number is personal data: it is only hashed ({@link LoginHash}),
 * never stored, logged or returned, and {@link #toString()} leaves it out.
 */
public record ParsedReport(ImportFormat format, String login, List<ReportRow> rows) {

    public ParsedReport {
        rows = List.copyOf(rows);
    }

    @Override
    public String toString() {
        return "ParsedReport[format=" + format + ", login=" + (login == null ? "none" : "[hidden]") + ", rows="
                + rows.size() + "]";
    }
}
