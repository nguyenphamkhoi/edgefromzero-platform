package com.edgefromzero.common.html;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** ADR 0009's allowlist and XSS list on both policies, without Spring. */
class HtmlSanitizerTest {

    private final HtmlSanitizer sanitizer = new HtmlSanitizer();

    private String post(String html) {
        return sanitizer.sanitize(html, SanitizerPolicy.POST).html();
    }

    @ParameterizedTest
    @EnumSource(SanitizerPolicy.class)
    void sanitize_xssList_leavesNoActiveContent(SanitizerPolicy policy) {
        var dirty = """
                <p onclick="alert(1)">Hi<script>alert(2)</script></p>\
                <img src="x" onerror="alert(3)">\
                <a href="javascript:alert(4)">js</a>\
                <iframe src="https://evil.example/"></iframe>\
                <p style="color:red">styled</p>\
                <img src="data:image/png;base64,AAAA">\
                <img src="https://evil.example/a.png">\
                <svg><circle onload="alert(5)"></circle></svg>\
                <div data-youtube-id="short"></div>\
                <div data-youtube-id="dQw4w9WgXcQ&quot;onload=x"></div>\
                <style>p{}</style>""";

        var html = sanitizer.sanitize(dirty, policy).html();

        assertThat(html)
                .doesNotContain(
                        "script", "onclick", "onerror", "onload", "javascript:", "iframe", "style=", "<style", "data:")
                .doesNotContain("evil", "svg", "<img", "data-youtube-id", "alert(");
        assertThat(html).contains("<p>Hi</p>", ">js</a>", "<p>styled</p>").doesNotContain("href");
    }

    @ParameterizedTest
    @EnumSource(SanitizerPolicy.class)
    void sanitize_twice_changesNothing(SanitizerPolicy policy) {
        var dirty = """
                <h2>Title</h2><p>A <strong>b</strong> &amp; <em>c</em> <u>u</u> <s>s</s> &lt;tag&gt; "q" 'a'</p>\
                <ul><li>one</li></ul><ol><li>two</li></ol><blockquote>quote</blockquote>\
                <pre><code class="language-java">if (a < b) {}</code></pre><hr><br>\
                <table><thead><tr><th>h</th></tr></thead><tbody><tr><td>d</td></tr></tbody></table>\
                <a href="https://example.com/a?b=1&c=2">link</a> <a href="mailto:a@example.com">mail</a>\
                <img src="/media/content/2026/0192aaaa-bbbb.png" alt="Chart">\
                <div data-youtube-id="dQw4w9WgXcQ">inner</div><div data-callout="tip"><p>Tip</p></div>\
                <p>Ünïcödé — ✓</p>""";

        var once = sanitizer.sanitize(dirty, policy).html();
        var twice = sanitizer.sanitize(once, policy).html();

        assertThat(twice).isEqualTo(once);
    }

    @Test
    void sanitize_allowedContent_isKept() {
        var html = post("<h2>T</h2><h3>U</h3><h4>V</h4><pre><code class=\"language-java\">x</code></pre>"
                + "<img src=\"/media/content/2026/0192aaaa-bbbb.jpg\" alt=\"Chart\" width=\"5\">"
                + "<div data-youtube-id=\"dQw4w9WgXcQ\">x</div><div data-callout=\"warning\"><p>W</p></div>"
                + "<a href=\"https://example.com\">e</a>");

        assertThat(html)
                .contains("<h2>T</h2><h3>U</h3><h4>V</h4>")
                .contains("<pre><code class=\"language-java\">x</code></pre>")
                .contains("<img src=\"/media/content/2026/0192aaaa-bbbb.jpg\" alt=\"Chart\">")
                .contains("<div data-youtube-id=\"dQw4w9WgXcQ\"></div>")
                .contains("<div data-callout=\"warning\"><p>W</p></div>")
                .contains("<a href=\"https://example.com\">e</a>");
    }

    @Test
    void sanitize_postLinks_getNoRel_forumLinks_getUgcRel() {
        var dirty = "<a href=\"https://example.com\" rel=\"opener\" target=\"_blank\">e</a>";

        assertThat(post(dirty)).isEqualTo("<a href=\"https://example.com\">e</a>");
        assertThat(sanitizer.sanitize(dirty, SanitizerPolicy.FORUM).html())
                .isEqualTo("<a href=\"https://example.com\" rel=\"noopener noreferrer nofollow ugc\">e</a>");
    }

    @Test
    void sanitize_relativeOrOtherProtocolLink_losesItsHref() {
        assertThat(post("<a href=\"/posts/x/\">a</a><a href=\"ftp://x\">b</a>")).isEqualTo("<a>a</a><a>b</a>");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"../media/a/b.png", "/media/../../etc/passwd.png", "/media/a.png", "/media/a/b.gif", "/x/a/b.png"
            })
    void sanitize_imageOutsideOwnUploads_isRemoved(String src) {
        assertThat(post("<p>a<img src=\"" + src + "\">b</p>")).isEqualTo("<p>ab</p>");
    }

    @Test
    void sanitize_classOutsidePreCode_orNotALanguage_isRemoved() {
        assertThat(post("<p class=\"x\"><code class=\"language-js\">a</code></p>"))
                .isEqualTo("<p><code>a</code></p>");
        assertThat(post("<pre><code class=\"evil language-js\">a</code></pre>")).isEqualTo("<pre><code>a</code></pre>");
    }

    @Test
    void sanitize_plainDivOrUnknownCallout_isUnwrapped() {
        assertThat(post("<div><p>a</p></div><div data-callout=\"danger\"><p>b</p></div>"))
                .isEqualTo("<p>a</p><p>b</p>");
    }

    @Test
    void sanitize_disallowedTags_keepTheirText() {
        assertThat(post("<h1>Big</h1><span>s</span>")).isEqualTo("Bigs");
    }

    @Test
    void sanitize_text_isThePlainTextOfTheResult() {
        var result = sanitizer.sanitize(
                "<h2>Risk</h2><p>One <strong>R</strong></p><script>x()</script>", SanitizerPolicy.POST);

        assertThat(result.text()).isEqualTo("Risk One R");
    }

    @Test
    void sanitize_null_isEmpty() {
        var result = sanitizer.sanitize(null, SanitizerPolicy.FORUM);

        assertThat(result.html()).isEmpty();
        assertThat(result.text()).isEmpty();
    }

    @Test
    void sanitize_overTheLimit_isValidationFailed() {
        var forum = "a".repeat(50_001);
        var post = "a".repeat(300_001);

        assertThat(sanitizer.sanitize("a".repeat(50_000), SanitizerPolicy.FORUM).html())
                .hasSize(50_000);
        assertThatThrownBy(() -> sanitizer.sanitize(forum, SanitizerPolicy.FORUM))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThat(sanitizer.sanitize(forum, SanitizerPolicy.POST).html()).hasSize(50_001);
        assertThatThrownBy(() -> sanitizer.sanitize(post, SanitizerPolicy.POST)).isInstanceOf(BusinessException.class);
    }

    // --- Quote blocks (FRM-04, FORUM only)

    private String forum(String html) {
        return sanitizer.sanitize(html, SanitizerPolicy.FORUM).html();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/forum/t/12/how-much-do-you-risk",
                "/forum/t/12/how-much-do-you-risk#reply-3",
                "/forum/t/1/thread"
            })
    void sanitize_forumQuoteWithHandleAndLink_isKept(String link) {
        var quote = "<blockquote data-quote=\"ada_1\" data-quote-link=\"" + link + "\"><p>Risk 1 %</p></blockquote>";

        assertThat(forum(quote)).isEqualTo(quote);
        assertThat(forum(forum(quote))).isEqualTo(quote);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "data-quote=\"Ada\" data-quote-link=\"/forum/t/12/x\"",
                "data-quote=\"ada\" data-quote-link=\"https://evil.example/forum/t/12/x\"",
                "data-quote=\"ada\" data-quote-link=\"/forum/t/12/x#reply-0\"",
                "data-quote=\"ada\" data-quote-link=\"/forum/t/0/x\"",
                "data-quote=\"ada\" data-quote-link=\"javascript:alert(1)\"",
                "data-quote=\"ada\"",
                "data-quote-link=\"/forum/t/12/x\""
            })
    void sanitize_forumQuoteWithAnotherValue_isAPlainBlockquote(String attributes) {
        assertThat(forum("<blockquote " + attributes + "><p>x</p></blockquote>"))
                .isEqualTo("<blockquote><p>x</p></blockquote>");
    }

    @Test
    void sanitize_forumQuoteLinkWithTooLongSlug_isAPlainBlockquote() {
        var link = "/forum/t/12/" + "a".repeat(81);

        assertThat(forum("<blockquote data-quote=\"ada\" data-quote-link=\"" + link + "\">x</blockquote>"))
                .isEqualTo("<blockquote>x</blockquote>");
    }

    @Test
    void sanitize_postPolicy_dropsQuoteAttributes() {
        assertThat(post("<blockquote data-quote=\"ada\" data-quote-link=\"/forum/t/1/x\">x</blockquote>"))
                .isEqualTo("<blockquote>x</blockquote>");
    }

    @Test
    void sanitize_quoteInsideAQuote_isFlattened() {
        var nested = "<blockquote data-quote=\"ada\" data-quote-link=\"/forum/t/1/x\"><blockquote data-quote=\"bob\""
                + " data-quote-link=\"/forum/t/1/x#reply-1\"><p>inner</p></blockquote><p>outer</p></blockquote>";

        assertThat(forum(nested))
                .isEqualTo("<blockquote data-quote=\"ada\" data-quote-link=\"/forum/t/1/x\"><p>inner</p><p>outer</p>"
                        + "</blockquote>");
    }

    @Test
    void sanitize_quoteOverAThousandCharacters_isValidationFailed() {
        var open = "<blockquote data-quote=\"ada\" data-quote-link=\"/forum/t/1/x\">";

        assertThat(forum(open + "a".repeat(1_000) + "</blockquote>")).contains("a".repeat(1_000));
        assertThatThrownBy(() -> forum(open + "a".repeat(1_001) + "</blockquote>"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThat(forum("<blockquote>" + "a".repeat(1_001) + "</blockquote>")).contains("a".repeat(1_001));
    }

    // --- Mention links (FRM-05)

    private static final String MENTION_REL = " rel=\"noopener noreferrer nofollow ugc\"";

    @Test
    void sanitize_forumMentionLink_keepsItsRelativeHref() {
        var html = forum("<p><a data-mention=\"x\" href=\"/members/ada_1\">@ada_1</a></p>");

        assertThat(html).isEqualTo("<p><a data-mention=\"\" href=\"/members/ada_1\"" + MENTION_REL + ">@ada_1</a></p>");
        assertThat(forum(html)).isEqualTo(html);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"/members/AB", "/members/ada/x", "/members/ada?x=1", "/posts/x/", "//evil.example/members/a"})
    void sanitize_forumMentionWithAnotherHref_isAPlainLinkWithoutHref(String href) {
        assertThat(forum("<a data-mention href=\"" + href + "\">x</a>")).isEqualTo("<a" + MENTION_REL + ">x</a>");
    }

    @Test
    void sanitize_forumMentionWithAbsoluteHref_losesTheMentionAttribute() {
        assertThat(forum("<a data-mention href=\"https://example.com/members/ada\">x</a>"))
                .isEqualTo("<a href=\"https://example.com/members/ada\"" + MENTION_REL + ">x</a>");
    }

    @Test
    void sanitize_relativeProfileHrefWithoutMention_orPostPolicy_isDropped() {
        assertThat(forum("<a href=\"/members/ada\">x</a>")).isEqualTo("<a" + MENTION_REL + ">x</a>");
        assertThat(post("<a data-mention href=\"/members/ada\">x</a>")).isEqualTo("<a>x</a>");
    }

    // --- Post links (CMS-08)

    @Test
    void sanitize_forumPostLink_keepsItsRelativeHref() {
        var html = forum("<p><a href=\"/posts/risk-per-trade/\">Read the post</a></p>");

        assertThat(html).isEqualTo("<p><a href=\"/posts/risk-per-trade/\"" + MENTION_REL + ">Read the post</a></p>");
        assertThat(forum(html)).isEqualTo(html);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/posts/Risk/", "/posts/risk", "/posts/a/b/", "/posts/x/?y=1", "//evil.example/posts/x/"})
    void sanitize_forumOtherRelativePostHref_isDropped(String href) {
        assertThat(forum("<a href=\"" + href + "\">x</a>")).isEqualTo("<a" + MENTION_REL + ">x</a>");
    }

    @Test
    void sanitize_relativePostHref_postPolicy_isDropped() {
        assertThat(post("<a href=\"/posts/x/\">x</a>")).isEqualTo("<a>x</a>");
    }
}
