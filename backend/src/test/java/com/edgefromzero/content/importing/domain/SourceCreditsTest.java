package com.edgefromzero.content.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SourceCreditsTest {

    @Test
    void scan_creditLines_draftThePost() {
        var scan = SourceCredits.scan("<p>Intro.</p><p><strong>Source:</strong> a book</p><ul><li>Credits: someone</li>"
                + "</ul><h3>References</h3><p>Line one<br>Via: a newsletter</p><p>Adapted from a talk.</p>");

        assertThat(scan.drafts()).isTrue();
        assertThat(scan.creditLines())
                .hasSize(5)
                .allSatisfy(line -> assertThat(line).startsWith("A source credit makes this post a Draft"));
        assertThat(scan.creditLines().get(0)).endsWith("\"Source: a book\"");
        assertThat(scan.creditLines().get(3)).endsWith("\"Via: a newsletter\"");
    }

    @Test
    void scan_softPhrasesAndCode_areWarningsOrIgnored() {
        var scan = SourceCredits.scan("<p>According to the docs, this works.</p><p>It is based on volume.</p>"
                + "<pre><code>Source: not a credit</code></pre><p>The source: inline is fine</p>"
                + "<blockquote><p>Sources say otherwise</p></blockquote>");

        assertThat(scan.drafts()).isFalse();
        assertThat(scan.warnings()).hasSize(2);
        assertThat(scan.warnings().get(0)).contains("\"according to\"");
        assertThat(scan.warnings().get(1)).contains("\"based on\"");
    }

    @Test
    void scan_emptyBody_findsNothing() {
        assertThat(SourceCredits.scan(null).drafts()).isFalse();
        assertThat(SourceCredits.scan("<p>  </p>").warnings()).isEmpty();
    }
}
