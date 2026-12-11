package com.edgefromzero.content.post.domain;

import java.util.regex.Pattern;

/**
 * The Reading time of a Post (CMS-12): the words of its plain text divided by 220, rounded half up, at least one minute.
 * A word is a run of characters between whitespace.
 */
public final class ReadingTime {

    public static final int WORDS_PER_MINUTE = 220;

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private ReadingTime() {}

    /** The minutes for {@code bodyText}; null or blank text is one minute. */
    public static int minutes(String bodyText) {
        return Math.max(1, (int) Math.round(words(bodyText) / (double) WORDS_PER_MINUTE));
    }

    static int words(String text) {
        if (text == null) {
            return 0;
        }
        var stripped = text.strip();
        return stripped.isEmpty() ? 0 : WHITESPACE.split(stripped).length;
    }
}
