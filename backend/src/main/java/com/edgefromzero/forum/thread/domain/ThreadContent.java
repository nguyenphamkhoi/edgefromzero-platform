package com.edgefromzero.forum.thread.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A Thread's title and first post. The title is plain text: trimmed, every run of white space (line breaks included)
 * made one space, 10–120 characters. The body is HTML already cleaned by the FORUM policy with its plain text, which must
 * hold at least one character that is not white space.
 */
public record ThreadContent(String title, String bodyHtml, String bodyText) {

    public static final int TITLE_MIN = 10;
    public static final int TITLE_MAX = 120;
    /** The longest Slug (Phase 2 decision 15's length). */
    public static final int SLUG_MAX = 80;
    /** The Slug of a title without a letter or digit of {@code [a-z0-9]}: the number stays the key. */
    public static final String FALLBACK_SLUG = "thread";

    private static final Pattern WHITE_SPACE = Pattern.compile("\\s+");
    private static final Pattern OUTSIDE = Pattern.compile("[^a-z0-9]+");

    /** Checks the fields; {@code bodyHtml} and {@code bodyText} come from the sanitizer. */
    public static ThreadContent of(String title, String bodyHtml, String bodyText) {
        return new ThreadContent(title(title), bodyHtml, bodyText(bodyText));
    }

    static String title(String raw) {
        var title = raw == null ? "" : WHITE_SPACE.matcher(raw.strip()).replaceAll(" ");
        var length = title.codePointCount(0, title.length());
        if (length < TITLE_MIN || length > TITLE_MAX) {
            throw new ThreadRejectedException("title must be 10 to 120 characters.");
        }
        return title;
    }

    private static String bodyText(String text) {
        if (text == null || text.isBlank()) {
            throw new ThreadRejectedException("bodyHtml must hold some text.");
        }
        return text;
    }

    /**
     * The Slug of the title (decision 15's rule: lower case, every run outside {@code [a-z0-9]} one {@code -}, trimmed),
     * cut to 80 characters; {@code thread} when nothing is left.
     */
    public String slug() {
        var slug = trimDashes(OUTSIDE.matcher(title.toLowerCase(Locale.ROOT)).replaceAll("-"));
        if (slug.length() > SLUG_MAX) {
            slug = trimDashes(slug.substring(0, SLUG_MAX));
        }
        return slug.isEmpty() ? FALLBACK_SLUG : slug;
    }

    private static String trimDashes(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '-') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == '-') {
            end--;
        }
        return value.substring(start, end);
    }
}
