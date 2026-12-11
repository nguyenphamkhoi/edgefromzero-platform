package com.edgefromzero.notification.newsletterissue.domain;

/**
 * The rules of an issue's subject and (already sanitized) body (NTF-07): a subject of 3 to 200 characters on one line
 * (plain text: the template escapes it), a body of at most 200 kB that is not empty.
 */
public final class IssueText {

    public static final int MIN_SUBJECT = 3;
    public static final int MAX_SUBJECT = 200;
    public static final int MAX_BODY = 200 * 1024;

    private IssueText() {}

    /** The subject stripped of surrounding spaces; throws {@link IssueRejectedException} when it breaks a rule. */
    public static String subject(String subject) {
        var value = subject == null ? "" : subject.strip();
        if (value.length() < MIN_SUBJECT || value.length() > MAX_SUBJECT) {
            throw new IssueRejectedException("The subject must be 3 to 200 characters.");
        }
        if (value.chars().anyMatch(c -> Character.isISOControl(c))) {
            throw new IssueRejectedException("The subject must be one line of plain text.");
        }
        return value;
    }

    /** Checks a sanitized body and its text; throws {@link IssueRejectedException} when it breaks a rule. */
    public static String body(String sanitizedHtml, String text) {
        if (sanitizedHtml.length() > MAX_BODY) {
            throw new IssueRejectedException("The body is longer than 200 kB.");
        }
        if (text.isBlank() && !sanitizedHtml.contains("<img") && !sanitizedHtml.contains("data-youtube-id")) {
            throw new IssueRejectedException("The body is empty.");
        }
        return sanitizedHtml;
    }
}
