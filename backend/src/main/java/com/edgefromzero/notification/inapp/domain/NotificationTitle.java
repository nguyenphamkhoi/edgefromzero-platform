package com.edgefromzero.notification.inapp.domain;

/**
 * The plain-text title of a Notification: one line (control characters and runs of white space become one space), at
 * most {@link #MAX} characters (code points, as PostgreSQL counts them); a longer title is cut and ends with an
 * ellipsis. A missing or blank title is a programming error of the caller ({@link IllegalArgumentException}).
 */
public record NotificationTitle(String value) {

    public static final int MAX = 200;
    static final String ELLIPSIS = "…";

    public NotificationTitle {
        if (value == null || value.isBlank() || value.codePointCount(0, value.length()) > MAX) {
            throw new IllegalArgumentException("A notification title has 1 to " + MAX + " characters");
        }
    }

    public static NotificationTitle of(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("A notification needs a title");
        }
        var line = oneLine(raw);
        if (line.isEmpty()) {
            throw new IllegalArgumentException("A notification needs a title");
        }
        if (line.codePointCount(0, line.length()) <= MAX) {
            return new NotificationTitle(line);
        }
        var end = line.offsetByCodePoints(0, MAX - 1);
        return new NotificationTitle(line.substring(0, end).stripTrailing() + ELLIPSIS);
    }

    /**
     * The fixed title of a {@code RULE_ALERT} (JRN-13, Phase 3 plan decision 27): from the rule's name and its limit
     * only, as {@code journal.rule.breached} carries no journal content. Another rule name or a limit below 1 is an
     * {@link IllegalArgumentException}.
     */
    public static String ruleAlert(String rule, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("A rule limit is 1 or more");
        }
        return switch (rule == null ? "" : rule) {
            case "AFTER_LOSS" ->
                "Rule alert: a trade within " + limit + (limit == 1 ? " minute" : " minutes") + " after a loss";
            case "MAX_PER_DAY" -> "Rule alert: more than " + limit + (limit == 1 ? " trade" : " trades") + " today";
            default -> throw new IllegalArgumentException("Unknown rule " + rule);
        };
    }

    /**
     * The fixed title of a {@code WEEKLY_REVIEW_DUE} (JRN-11, decision 27): from the ISO week only, as
     * {@code journal.weekly-review.due} carries no journal content. A week not of the form {@code yyyy-Www} is an
     * {@link IllegalArgumentException}.
     */
    public static String weeklyReviewDue(String isoWeek) {
        if (isoWeek == null || !isoWeek.matches("\\d{4}-W(0[1-9]|[1-4]\\d|5[0-3])")) {
            throw new IllegalArgumentException("Not an ISO week: " + isoWeek);
        }
        return "Your weekly review for " + isoWeek + " is ready";
    }

    private static String oneLine(String raw) {
        var out = new StringBuilder(raw.length());
        var space = false;
        for (var i = 0; i < raw.length(); ) {
            var cp = raw.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp) || Character.isISOControl(cp) || Character.isSpaceChar(cp)) {
                space = true;
                continue;
            }
            if (space && !out.isEmpty()) {
                out.append(' ');
            }
            space = false;
            out.appendCodePoint(cp);
        }
        return out.toString();
    }
}
