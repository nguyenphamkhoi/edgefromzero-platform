package com.edgefromzero.common.html;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** FRM-05: finding and linking Mention tokens in a cleaned forum body, without Spring. */
class MentionMarkupTest {

    private static final String REL = " rel=\"noopener noreferrer nofollow ugc\"";

    private final HtmlSanitizer sanitizer = new HtmlSanitizer();

    private String clean(String html) {
        return sanitizer.sanitize(html, SanitizerPolicy.FORUM).html();
    }

    private static String link(String handle) {
        return "<a data-mention=\"\" href=\"/members/" + handle + "\"" + REL + ">@" + handle + "</a>";
    }

    @Test
    void handlesIn_textTokens_areDistinctLowerCaseInDocumentOrder() {
        var html = clean("<p>Hi @Bob_1 and @ada, then @bob_1 again.</p><ul><li>@carl</li></ul>");

        assertThat(MentionMarkup.handlesIn(html)).containsExactly("bob_1", "ada", "carl");
    }

    @Test
    void handlesIn_codeBlocksLinkTextAndEmails_areNotTokens() {
        var html = clean("<p><code>@ada</code> <a href=\"https://x.example\">@bob</a> carl@example.com @@dan</p>"
                + "<pre><code>@eve</code></pre>");

        assertThat(MentionMarkup.handlesIn(html)).isEmpty();
    }

    @Test
    void handlesIn_tooShortOrTooLongHandles_areNotTokens() {
        var html = clean("<p>@ab @" + "a".repeat(21) + " @" + "a".repeat(20) + "</p>");

        assertThat(MentionMarkup.handlesIn(html)).containsExactly("a".repeat(20));
    }

    @Test
    void handlesIn_existingMentionLink_isReadAsText() {
        var html = clean("<p><a data-mention href=\"/members/ada\">@carl</a></p>");

        assertThat(MentionMarkup.handlesIn(html)).containsExactly("carl");
    }

    @Test
    void link_knownHandles_becomeLinksAndOthersStayText() {
        var html = clean("<p>Hi @Ada and @ghost, <strong>@bob</strong>!</p>");

        var linked = MentionMarkup.link(html, Set.of("ada", "bob"));

        assertThat(linked.html())
                .isEqualTo("<p>Hi " + link("ada") + " and @ghost, <strong>" + link("bob") + "</strong>!</p>");
        assertThat(linked.text()).isEqualTo("Hi @ada and @ghost, @bob!");
        assertThat(sanitizer.sanitize(linked.html(), SanitizerPolicy.FORUM).html())
                .isEqualTo(linked.html());
    }

    @Test
    void link_forgedAnchor_isUnwrappedAndResolvedAgain() {
        var html = clean("<p><a data-mention href=\"/members/admin\">@ada</a> and"
                + " <a data-mention href=\"/members/root\">see this</a></p>");

        var linked = MentionMarkup.link(html, Set.of("ada", "root"));

        assertThat(linked.html()).isEqualTo("<p>" + link("ada") + " and see this</p>");
    }

    @Test
    void link_tokenAcrossAnUnwrappedLink_joinsTheTextAround() {
        var html = clean("<p>x<a data-mention href=\"/members/ada\">@ada</a>y</p>");

        assertThat(MentionMarkup.link(html, Set.of("ada")).html()).isEqualTo("<p>x@aday</p>");
    }

    @Test
    void link_noHandles_unwrapsEveryMentionLink() {
        var html = clean("<p>a <a data-mention href=\"/members/ada\">@ada</a></p>");

        assertThat(MentionMarkup.link(html, Set.of()).html()).isEqualTo("<p>a @ada</p>");
    }

    @Test
    void link_bodyWithoutTokens_isUnchanged() {
        var html = clean("<p>a &lt;b&gt; &amp; <em>c</em></p><pre><code class=\"language-java\">x</code></pre>");

        assertThat(MentionMarkup.link(html, Set.of("ada")).html()).isEqualTo(html);
    }

    @Test
    void link_manyHandles_linksOnlyTheGivenOnes() {
        var text = IntStream.rangeClosed(1, 11).mapToObj(i -> "@user" + i).collect(Collectors.joining(" "));

        var linked = MentionMarkup.link(clean("<p>" + text + "</p>"), Set.of("user11"));

        assertThat(linked.html()).contains(link("user11")).contains("@user1 ");
        assertThat(linked.html().split("data-mention", -1)).hasSize(2);
    }
}
