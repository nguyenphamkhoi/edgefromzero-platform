package com.edgefromzero.common.html;

/**
 * The two allowlists of ADR 0009. Both allow the same tags and attributes; they differ in the length limit and in the
 * {@code rel} that forum links get, because forum content comes from any Member.
 */
public enum SanitizerPolicy {
    /** Blog Posts by Authors: at most 300 000 characters. */
    POST(300_000, null),
    /** Forum Threads and Replies by Members: at most 50 000 characters, links get {@code rel="… nofollow ugc"}. */
    FORUM(50_000, "noopener noreferrer nofollow ugc");

    private final int maxLength;
    private final String linkRel;

    SanitizerPolicy(int maxLength, String linkRel) {
        this.maxLength = maxLength;
        this.linkRel = linkRel;
    }

    /** The longest input accepted, in characters. */
    public int maxLength() {
        return maxLength;
    }

    /** The {@code rel} every link gets, or null for none. */
    String linkRel() {
        return linkRel;
    }
}
