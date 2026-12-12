package com.edgefromzero.content.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import java.util.List;
import org.junit.jupiter.api.Test;

class OldSiteHtmlTest {

    private static final String SHA_CHART = "a".repeat(64);
    private static final String SHA_DIAGRAM = "b".repeat(64);
    private static final BundleImages IMAGES = new BundleImages(List.of(
            new BundleImages.Image("chart.png", "chart.png", SHA_CHART, 10),
            new BundleImages.Image("root-diagram.png", "/images/shared/diagram.png", SHA_DIAGRAM, 20),
            new BundleImages.Image("photo.webp", "photo.webp", "c".repeat(64), 30)));

    private static String page(String article) {
        return "<!DOCTYPE html><html><head><title>T | EdgeFromZero</title><script src=\"/_astro/x.js\"></script>"
                + "<style>p{}</style></head><body><header class=\"site\"><nav><a href=\"/\">Home</a></nav></header>"
                + "<main>" + article + "</main><footer>© EdgeFromZero</footer></body></html>";
    }

    private static final String HEADER = "<header class=\"post-header\"><h1>Title</h1>"
            + "<time datetime=\"2024-03-01\">1 March 2024</time>"
            + "<ul><li><a href=\"/topics/python/\">Python</a></li></ul></header>";

    @Test
    void convert_articleWithChrome_keepsOnlyTheBody() {
        var converted = OldSiteHtml.convert(
                page("<article>" + HEADER + "<nav class=\"toc\"><a href=\"#a\">A</a></nav>"
                        + "<div class=\"prose\"><h2 id=\"setup\"><a class=\"heading-anchor\" href=\"#setup\">#</a>Setup"
                        + "</h2><p>Hello <em>there</em>.</p><button class=\"copy\">Copy</button></div></article>"),
                IMAGES);

        assertThat(converted.html()).isEqualTo("<h2>Setup</h2><p>Hello <em>there</em>.</p>");
        assertThat(converted.warnings()).isEmpty();
    }

    @Test
    void convert_withoutArticle_takesMain_andWithoutEither_isRefused() {
        assertThat(OldSiteHtml.convert(page("<p>Only main</p>"), IMAGES).html()).isEqualTo("<p>Only main</p>");
        assertThatThrownBy(() -> OldSiteHtml.convert("<html><body><p>x</p></body></html>", IMAGES))
                .isInstanceOf(ImportRefusedException.class)
                .hasMessageContaining("<article> or <main>");
        assertThatThrownBy(() -> OldSiteHtml.convert("  ", IMAGES)).isInstanceOf(ImportRefusedException.class);
        assertThatThrownBy(() -> OldSiteHtml.convert("x".repeat(OldSiteHtml.MAX_LENGTH + 1), IMAGES))
                .hasMessageContaining("2 MB");
    }

    @Test
    void convert_shikiBlock_becomesPlainCodeWithLanguageAndLines() {
        var converted = OldSiteHtml.convert(
                page("<article><pre class=\"astro-code github-dark\" style=\"background:#000\" tabindex=\"0\""
                        + " data-language=\"python\"><code><span class=\"line\"><span style=\"color:#F97583\">def"
                        + "</span><span> f():</span></span>\n<span class=\"line\"><span>    return 1 &lt; 2</span>"
                        + "</span></code></pre></article>"),
                IMAGES);

        assertThat(converted.html())
                .isEqualTo("<pre><code class=\"language-python\">def f():\n    return 1 &lt; 2</code></pre>");
    }

    @Test
    void convert_codeBlockWithClassLanguageOrNone_keepsWhatItCan() {
        var converted = OldSiteHtml.convert(
                page("<article><pre><code class=\"language-Bash\">ls -la</code></pre><pre>plain</pre>"
                        + "<pre data-language=\"not valid!\"><code>x</code></pre></article>"),
                IMAGES);

        assertThat(converted.html())
                .isEqualTo("<pre><code class=\"language-bash\">ls -la</code></pre><pre><code>plain</code></pre>"
                        + "<pre><code>x</code></pre>");
    }

    @Test
    void convert_noteWarningAndTipQuotes_becomeCallouts() {
        var converted = OldSiteHtml.convert(
                page("<article><blockquote><p><strong>Note:</strong> Remember this.</p></blockquote>"
                        + "<blockquote><p><strong>Warning</strong>: Careful.</p><p>Second.</p></blockquote>"
                        + "<blockquote><strong>Tip:</strong> Short.</blockquote>"
                        + "<blockquote><p>A plain <strong>Note:</strong> quote.</p></blockquote>"
                        + "<blockquote><p><strong>Remark:</strong> other.</p></blockquote></article>"),
                IMAGES);

        assertThat(converted.html())
                .isEqualTo("<div data-callout=\"note\"><p>Remember this.</p></div>"
                        + "<div data-callout=\"warning\"><p>Careful.</p><p>Second.</p></div>"
                        + "<div data-callout=\"tip\">Short.</div>"
                        + "<blockquote><p>A plain <strong>Note:</strong> quote.</p></blockquote>"
                        + "<blockquote><p><strong>Remark:</strong> other.</p></blockquote>");
    }

    @Test
    void convert_youtubeEmbeds_becomeClickToLoadPlaceholders_andTimestampLinksStay() {
        var converted = OldSiteHtml.convert(
                page(
                        "<article><lite-youtube videoid=\"dQw4w9WgXcQ\"></lite-youtube>"
                                + "<div class=\"video\" data-youtube-id=\"abcdefghijk\"><iframe"
                                + " src=\"https://www.youtube.com/embed/abcdefghijk\"></iframe></div>"
                                + "<iframe src=\"https://www.youtube-nocookie.com/embed/ABCDEFGHIJK?start=10\"></iframe>"
                                + "<iframe src=\"https://player.example.com/v/1\"></iframe>"
                                + "<p><a href=\"https://www.youtube.com/watch?v=dQw4w9WgXcQ&amp;t=90s\">1:30</a></p></article>"),
                IMAGES);

        assertThat(converted.html())
                .startsWith("<div data-youtube-id=\"dQw4w9WgXcQ\"></div><div data-youtube-id=\"abcdefghijk\"></div>"
                        + "<div data-youtube-id=\"ABCDEFGHIJK\"></div><iframe")
                .endsWith("<p><a href=\"https://www.youtube.com/watch?v=dQw4w9WgXcQ&amp;t=90s\">1:30</a></p>");
        var clean = new HtmlSanitizer().sanitize(converted.html(), SanitizerPolicy.POST);
        assertThat(clean.html()).doesNotContain("iframe").contains("t=90s");
        assertThat(OldSiteHtml.removedBySanitizer(converted.html(), clean.html()))
                .containsExactly("The sanitizer removed <iframe> ×1.");
    }

    @Test
    void convert_images_pointToTheirOriginalsPlaceholder_onceBySha() {
        var converted = OldSiteHtml.convert(
                page("<article><picture><source srcset=\"/_astro/chart.Bx12ab.avif\"><img"
                        + " src=\"/_astro/chart.Bx12ab.webp\" alt=\"A chart\" width=\"800\" loading=\"lazy\"></picture>"
                        + "<img src=\"/images/shared/diagram.png?v=2\" alt=\"Diagram\">"
                        + "<img src=\"./chart.png\" alt=\"Again\"><img src=\"https://example.com/x.png\" alt=\"x\">"
                        + "</article>"),
                IMAGES);

        assertThat(converted.html())
                .isEqualTo("<img src=\"/media/content/sha256/" + SHA_CHART + ".png\" alt=\"A chart\">"
                        + "<img src=\"/media/content/sha256/" + SHA_DIAGRAM + ".png\" alt=\"Diagram\">"
                        + "<img src=\"/media/content/sha256/" + SHA_CHART + ".png\" alt=\"Again\">");
        assertThat(converted.images())
                .extracting(use -> use.image().name(), OldSiteHtml.ImageUse::alt)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("chart.png", "A chart"),
                        org.assertj.core.groups.Tuple.tuple("root-diagram.png", "Diagram"));
        assertThat(converted.warnings()).singleElement().asString().contains("outside image");
        var clean = new HtmlSanitizer().sanitize(converted.html(), SanitizerPolicy.POST);
        assertThat(clean.html()).isEqualTo(converted.html());
    }

    @Test
    void convert_webpOnlyOrMissingImage_isRefusedNamingIt() {
        assertThatThrownBy(() -> OldSiteHtml.convert(
                        page("<article><img src=\"/_astro/photo.Ab12.webp\" alt=\"p\"></article>"), IMAGES))
                .isInstanceOf(ImportRefusedException.class)
                .hasMessageContaining("photo.webp is WEBP");
        assertThatThrownBy(() -> OldSiteHtml.convert(
                        page("<article><img src=\"/_astro/missing.Ab12.png\" alt=\"p\"></article>"), IMAGES))
                .hasMessageContaining("no original 'missing.*'");
        assertThatThrownBy(() -> OldSiteHtml.convert(
                        page("<article><img src=\"/images/other.png\" alt=\"p\"></article>"), IMAGES))
                .hasMessageContaining("/images/other.png is not in the bundle");
    }

    @Test
    void removedBySanitizer_unknownElements_areWarningsWithTheirCount() {
        var converted = OldSiteHtml.convert(
                page("<article><figure><p>In a figure</p><figcaption>Caption</figcaption></figure>"
                        + "<tweet-embed data-id=\"1\">Tweet</tweet-embed><tweet-embed>Again</tweet-embed>"
                        + "<h5>Small heading</h5><span>kept text</span></article>"),
                IMAGES);
        var clean = new HtmlSanitizer().sanitize(converted.html(), SanitizerPolicy.POST);

        assertThat(OldSiteHtml.removedBySanitizer(converted.html(), clean.html()))
                .containsExactly(
                        "The sanitizer removed <figcaption> ×1.",
                        "The sanitizer removed <figure> ×1.",
                        "The sanitizer removed <h5> ×1.",
                        "The sanitizer removed <tweet-embed> ×2.");
        assertThat(clean.text()).contains("Caption", "Tweet", "kept text");
    }
}
