package com.edgefromzero.common.event;

/** Matches an event type against a subscriber pattern, word by word (words are separated by dots). */
public final class TopicPattern {

    private TopicPattern() {}

    /** {@code *} matches exactly one word, {@code #} zero or more words; any other word must be equal. */
    public static boolean matches(String pattern, String type) {
        return match(pattern.split("\\.", -1), 0, type.split("\\.", -1), 0);
    }

    private static boolean match(String[] pattern, int p, String[] type, int t) {
        if (p == pattern.length) {
            return t == type.length;
        }
        var word = pattern[p];
        if (word.equals("#")) {
            for (int skip = t; skip <= type.length; skip++) {
                if (match(pattern, p + 1, type, skip)) {
                    return true;
                }
            }
            return false;
        }
        if (t == type.length) {
            return false;
        }
        return (word.equals("*") || word.equals(type[t])) && match(pattern, p + 1, type, t + 1);
    }
}
