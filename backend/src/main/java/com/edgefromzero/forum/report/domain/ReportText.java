package com.edgefromzero.forum.report.domain;

/**
 * The optional text of a Report: plain text, trimmed, at most {@link #MAX} characters (code points), required for
 * {@link ReportReason#OTHER}; a blank text counts as none. It is shown only to holders of {@code REPORT_READ} and never
 * leaves the forum in an event, a log or a notification.
 */
public final class ReportText {

    public static final int MAX = 500;

    private ReportText() {}

    /** The text as stored: trimmed, null when absent or blank; {@link ReportRejectedException} when it breaks a rule. */
    public static String of(ReportReason reason, String raw) {
        var text = raw == null ? null : raw.strip();
        if (text != null && text.isEmpty()) {
            text = null;
        }
        if (text == null && reason == ReportReason.OTHER) {
            throw ReportRejectedException.invalid("text is required for the reason OTHER.");
        }
        if (text != null && text.codePointCount(0, text.length()) > MAX) {
            throw ReportRejectedException.invalid("text must be at most " + MAX + " characters.");
        }
        return text;
    }
}
