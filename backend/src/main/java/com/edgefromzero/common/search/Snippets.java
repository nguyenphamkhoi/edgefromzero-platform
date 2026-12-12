package com.edgefromzero.common.search;

import java.util.ArrayList;
import java.util.List;

/**
 * Snippets of PostgreSQL's {@code ts_headline} as plain-text segments (ADR 0015, CMS-09). A search query strips the
 * two {@link #MARKERS} from the text it passes to {@code ts_headline} ({@code translate(text, MARKERS, '')}) and asks
 * for them as {@code StartSel} and {@code StopSel} ({@link #HEADLINE_OPTIONS}), so the output holds no markup at all:
 * {@link #split} turns it into segments that a page renders as text.
 */
public final class Snippets {

    /** Starts a match in the headline. */
    public static final char START = '\u0001';

    /** Ends a match in the headline. */
    public static final char STOP = '\u0002';

    /** The two marker characters, removed from the searched text before {@code ts_headline} runs. */
    public static final String MARKERS = String.valueOf(START) + STOP;

    /** The {@code ts_headline} options: the markers, up to two fragments of 15 to 35 words. */
    public static final String HEADLINE_OPTIONS = "StartSel=" + START + ", StopSel=" + STOP
            + ", MaxWords=35, MinWords=15, ShortWord=3, MaxFragments=2, FragmentDelimiter=\" … \"";

    private Snippets() {}

    /**
     * The segments of a {@code ts_headline} output: the text between {@link #START} and {@link #STOP} is a match, the
     * rest is not; empty pieces are dropped and neighbours of the same kind joined; the ends are trimmed.
     */
    public static List<SnippetSegment> split(String headline) {
        var segments = new ArrayList<SnippetSegment>();
        if (headline == null) {
            return segments;
        }
        var text = headline.strip();
        var current = new StringBuilder();
        var inMatch = false;
        for (var i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            if (c == START || c == STOP) {
                add(segments, current.toString(), inMatch);
                current.setLength(0);
                inMatch = c == START;
            } else {
                current.append(c);
            }
        }
        add(segments, current.toString(), inMatch);
        return segments;
    }

    private static void add(List<SnippetSegment> segments, String text, boolean match) {
        if (text.isEmpty()) {
            return;
        }
        var last = segments.isEmpty() ? null : segments.getLast();
        if (last != null && last.match() == match) {
            segments.set(segments.size() - 1, new SnippetSegment(last.text() + text, match));
        } else {
            segments.add(new SnippetSegment(text, match));
        }
    }
}
