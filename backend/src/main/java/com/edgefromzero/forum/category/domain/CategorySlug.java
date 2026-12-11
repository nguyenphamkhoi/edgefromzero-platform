package com.edgefromzero.forum.category.domain;

import java.util.regex.Pattern;

/** A Category's Slug: 2–40 characters, runs of {@code [a-z0-9]} joined by single {@code -}; fixed at creation. */
public final class CategorySlug {

    public static final int MIN = 2;
    public static final int MAX = 40;

    private static final Pattern SLUG = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    private CategorySlug() {}

    /** The checked Slug, unchanged (no trimming or case folding: the client sends the exact Slug). */
    public static String of(String value) {
        if (value == null
                || value.length() < MIN
                || value.length() > MAX
                || !SLUG.matcher(value).matches()) {
            throw new CategoryRejectedException(
                    "slug must be 2 to 40 characters of a-z and 0-9, in runs joined by single dashes.");
        }
        return value;
    }
}
