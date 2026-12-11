package com.edgefromzero.forum.tag.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A Tag's name, checked, and the Slug made from it. The name is plain text: trimmed, every run of white space made one
 * space, 2–30 characters, no control character. The Slug follows Phase 2 decision 15's rule (lower case, every run
 * outside {@code [a-z0-9]} one {@code -}, trimmed), at most 30 characters; a name without a letter or digit of
 * {@code [a-z0-9]} is refused, since its Slug would be empty.
 */
public record TagName(String name, String slug) {

    public static final int MIN = 2;
    public static final int MAX = 30;

    private static final Pattern WHITE_SPACE = Pattern.compile("\\s+");
    private static final Pattern OUTSIDE = Pattern.compile("[^a-z0-9]+");

    public static TagName of(String raw) {
        var name = raw == null ? "" : WHITE_SPACE.matcher(raw.strip()).replaceAll(" ");
        var length = name.codePointCount(0, name.length());
        if (length < MIN || length > MAX) {
            throw new TagRejectedException("name must be 2 to 30 characters.");
        }
        if (name.codePoints().anyMatch(Character::isISOControl)) {
            throw new TagRejectedException("name must be plain text.");
        }
        var slug = slugOf(name);
        if (slug.isEmpty()) {
            throw new TagRejectedException("name needs at least one letter or digit (a-z, 0-9).");
        }
        return new TagName(name, slug);
    }

    /** Decision 15's rule, cut to 30 characters (lower-casing a few letters makes them longer). */
    static String slugOf(String name) {
        var slug = trimDashes(OUTSIDE.matcher(name.toLowerCase(Locale.ROOT)).replaceAll("-"));
        return slug.length() > MAX ? trimDashes(slug.substring(0, MAX)) : slug;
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
