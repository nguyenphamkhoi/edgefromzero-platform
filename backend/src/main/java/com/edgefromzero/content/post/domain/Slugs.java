package com.edgefromzero.content.post.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The old blog's {@code topicSlug} rule (Phase 2 decision 15), for Topics and Post Slugs: lower case, every run of
 * characters outside {@code [a-z0-9]} becomes one {@code -}, and {@code -} is trimmed from both ends.
 */
public final class Slugs {

    /** The longest Post Slug. */
    public static final int POST_MAX = 80;

    private static final Pattern OUTSIDE = Pattern.compile("[^a-z0-9]+");

    private Slugs() {}

    /** The slug of {@code text}; empty when the text has no letter or digit of {@code [a-z0-9]}. */
    public static String of(String text) {
        return trimDashes(OUTSIDE.matcher(text.toLowerCase(Locale.ROOT)).replaceAll("-"));
    }

    /** The first slug tried for a Post: the title's slug cut to 80 characters; refused when empty. */
    public static String ofTitle(String title) {
        var slug = cut(of(title), POST_MAX);
        if (slug.isEmpty()) {
            throw new PostRejectedException("title needs at least one letter or digit (a-z, 0-9) for its slug.");
        }
        return slug;
    }

    /** The {@code n}-th candidate (n from 1): the base itself, then {@code base-2}, {@code base-3} …, at most 80. */
    public static String candidate(String base, int n) {
        if (n <= 1) {
            return base;
        }
        var suffix = "-" + n;
        return cut(base, POST_MAX - suffix.length()) + suffix;
    }

    private static String cut(String slug, int max) {
        return slug.length() <= max ? slug : trimDashes(slug.substring(0, max));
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
