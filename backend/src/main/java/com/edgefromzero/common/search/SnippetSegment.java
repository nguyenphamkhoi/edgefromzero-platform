package com.edgefromzero.common.search;

/**
 * One piece of a search snippet (ADR 0015): plain text, never HTML; {@code match} marks a part that matched the query,
 * which the page wraps in {@code <mark>}.
 */
public record SnippetSegment(String text, boolean match) {}
