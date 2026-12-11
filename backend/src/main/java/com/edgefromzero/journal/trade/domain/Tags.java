package com.edgefromzero.journal.trade.domain;

import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The Tags of a Trade (Phase 3 plan, decision 10): each 1–30 of {@code [a-z0-9-]} after trimming and lower-casing, at most
 * 10, duplicates dropped; kept in alphabetical order so a Trade answers them the same way every time.
 */
public final class Tags {

    public static final int MAX = 10;

    private static final Pattern TAG = Pattern.compile("[a-z0-9-]{1,30}");

    private Tags() {}

    /** The checked set of {@code raw}; a broken rule is a {@link TradeRejectedException}. */
    public static List<String> of(List<String> raw) {
        var tags = new TreeSet<String>();
        if (raw != null) {
            for (var value : raw) {
                tags.add(tag(value));
            }
        }
        if (tags.size() > MAX) {
            throw new TradeRejectedException("A trade has at most " + MAX + " tags.");
        }
        return List.copyOf(tags);
    }

    /** One tag, trimmed and lower-cased; for the list filter too. */
    public static String tag(String value) {
        var tag = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (!TAG.matcher(tag).matches()) {
            throw new TradeRejectedException("A tag is 1 to 30 lower-case letters, digits or dashes.");
        }
        return tag;
    }
}
