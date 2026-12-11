package com.edgefromzero.common.search;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SnippetsTest {

    @Test
    void split_markedHeadline_givesTextAndMatchSegments() {
        var segments = Snippets.split("  We \u0001read\u0002 the \u0001manual\u0002 twice.  ");

        assertThat(segments)
                .containsExactly(
                        new SnippetSegment("We ", false),
                        new SnippetSegment("read", true),
                        new SnippetSegment(" the ", false),
                        new SnippetSegment("manual", true),
                        new SnippetSegment(" twice.", false));
    }

    @Test
    void split_adjacentMatches_areJoinedAndEmptyPiecesDropped() {
        var segments = Snippets.split("\u0001read\u0002\u0001ing\u0002\u0001\u0002 on");

        assertThat(segments).containsExactly(new SnippetSegment("reading", true), new SnippetSegment(" on", false));
    }

    @Test
    void split_markupInText_staysPlainText() {
        var segments = Snippets.split("<b>bold</b> \u0001x\u0002");

        assertThat(segments).containsExactly(new SnippetSegment("<b>bold</b> ", false), new SnippetSegment("x", true));
    }

    @Test
    void split_nullOrBlank_givesNoSegment() {
        assertThat(Snippets.split(null)).isEmpty();
        assertThat(Snippets.split("   ")).isEmpty();
    }

    @Test
    void headlineOptions_useTheMarkersAsSelectors() {
        assertThat(Snippets.HEADLINE_OPTIONS).contains("StartSel=\u0001", "StopSel=\u0002");
        assertThat(Snippets.MARKERS).isEqualTo("\u0001\u0002");
    }
}
