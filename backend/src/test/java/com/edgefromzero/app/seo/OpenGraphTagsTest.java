package com.edgefromzero.app.seo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.content.facade.PostDirectory.PublishedPost;
import com.edgefromzero.forum.facade.ThreadDirectory.ThreadSummary;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OpenGraphTagsTest {

    private static final String BASE = "https://beta.example.test";
    private static final String SHELL = """
            <!doctype html>
            <html lang="en">
              <head>
                <meta charset="UTF-8" />
                <title>EdgeFromZero</title>
                <meta name="description" content="Old description" />
                <script type="module" crossorigin src="/assets/index-abc.js"></script>
              </head>
              <body>
                <div id="root"></div>
              </body>
            </html>
            """;

    private static PublishedPost post(String kind, String title, String errorText, String coverKey, String coverAlt) {
        return new PublishedPost(
                UUID.randomUUID(),
                "my-post",
                title,
                "An excerpt.",
                kind,
                errorText,
                coverKey,
                coverAlt,
                null,
                Instant.parse("2026-12-01T10:00:00Z"),
                null);
    }

    private static ThreadSummary thread(String excerpt) {
        return new ThreadSummary(
                UUID.randomUUID(),
                42,
                "a-thread",
                "A thread title",
                excerpt,
                "general",
                Instant.parse("2026-12-01T10:00:00Z"),
                0);
    }

    @Test
    void forPost_articleWithCover_usesTitleExcerptMediaUrlAltAndCanonicalUrl() {
        var tags = OpenGraphTags.forPost(
                post("article", "Risk first", null, "public/content/2026/0192aa.png", "A chart"), "Site", BASE);

        assertThat(tags.title()).isEqualTo("Risk first");
        assertThat(tags.description()).isEqualTo("An excerpt.");
        assertThat(tags.imageUrl()).isEqualTo(BASE + "/media/content/2026/0192aa.png");
        assertThat(tags.imageAlt()).isEqualTo("A chart");
        assertThat(tags.url()).isEqualTo(BASE + "/posts/my-post/");
        assertThat(tags.siteName()).isEqualTo("Site");
    }

    @Test
    void forPost_gotchaWithoutCover_usesErrorTextAndDefaultImageWithoutAlt() {
        var tags = OpenGraphTags.forPost(post("gotcha", "Title", "KeyError: 'close'", null, "ignored"), "Site", BASE);

        assertThat(tags.title()).isEqualTo("KeyError: 'close'");
        assertThat(tags.imageUrl()).isEqualTo(BASE + "/og-default.png");
        assertThat(tags.imageAlt()).isNull();
    }

    @Test
    void forPost_coverWithBlankAlt_leavesAltOut() {
        var tags = OpenGraphTags.forPost(post("article", "T", null, "public/content/2026/x1.jpg", " "), "Site", BASE);

        assertThat(tags.imageAlt()).isNull();
        assertThat(tags.writeInto(SHELL)).doesNotContain("og:image:alt");
    }

    @Test
    void forThread_usesTitleExcerptDefaultImageAndCanonicalUrl() {
        var tags = OpenGraphTags.forThread(thread("First post\n\n  text"), "Site", BASE);

        assertThat(tags.title()).isEqualTo("A thread title");
        assertThat(tags.description()).isEqualTo("First post text");
        assertThat(tags.imageUrl()).isEqualTo(BASE + "/og-default.png");
        assertThat(tags.imageAlt()).isNull();
        assertThat(tags.url()).isEqualTo(BASE + "/forum/t/42/a-thread");
    }

    @Test
    void forThread_blankExcerpt_fallsBackToTheTitle() {
        assertThat(OpenGraphTags.forThread(thread("  \n "), "Site", BASE).description())
                .isEqualTo("A thread title");
    }

    @Test
    void oneLine_whiteSpaceRuns_areCollapsed() {
        assertThat(OpenGraphTags.oneLine("  a\tb\r\n c  d  ", "x")).isEqualTo("a b c d");
    }

    @Test
    void oneLine_exactly160Characters_isKept() {
        var text = "a".repeat(160);

        assertThat(OpenGraphTags.oneLine(text, "x")).isEqualTo(text);
    }

    @Test
    void oneLine_161Characters_isCutTo160WithEllipsis() {
        var line = OpenGraphTags.oneLine("a".repeat(161), "x");

        assertThat(line).hasSize(160).isEqualTo("a".repeat(159) + "…");
    }

    @Test
    void oneLine_cutAfterASpace_dropsTheTrailingSpace() {
        var line = OpenGraphTags.oneLine("a".repeat(158) + " bcd", "x");

        assertThat(line).isEqualTo("a".repeat(158) + "…");
    }

    @Test
    void oneLine_supplementaryCharacters_areCountedAndNeverSplit() {
        var smile = "😀";
        var line = OpenGraphTags.oneLine(smile.repeat(200), "x");

        assertThat(line.codePointCount(0, line.length())).isEqualTo(160);
        assertThat(line).isEqualTo(smile.repeat(159) + "…");
    }

    @Test
    void oneLine_null_givesTheFallback() {
        assertThat(OpenGraphTags.oneLine(null, "fallback")).isEqualTo("fallback");
    }

    @Test
    void escape_everySpecialCharacter_isReplaced() {
        assertThat(OpenGraphTags.escape("a&b<c>d\"e'f")).isEqualTo("a&amp;b&lt;c&gt;d&quot;e&#39;f");
    }

    @Test
    void writeInto_replacesTitleAndDescriptionAndInsertsTagsBeforeHeadEnd() {
        var tags = new OpenGraphTags(
                "Risk first",
                "An excerpt.",
                BASE + "/media/content/2026/c.png",
                "A chart",
                BASE + "/posts/risk-first/",
                "EdgeFromZero");

        var html = tags.writeInto(SHELL);

        assertThat(html)
                .contains("<title>Risk first · EdgeFromZero</title>")
                .doesNotContain("<title>EdgeFromZero</title>")
                .contains("<meta name=\"description\" content=\"An excerpt.\" />")
                .doesNotContain("Old description")
                .contains("<meta property=\"og:title\" content=\"Risk first\" />")
                .contains("<meta property=\"og:description\" content=\"An excerpt.\" />")
                .contains("<meta property=\"og:image\" content=\"" + BASE + "/media/content/2026/c.png\" />")
                .contains("<meta property=\"og:image:alt\" content=\"A chart\" />")
                .contains("<meta property=\"og:url\" content=\"" + BASE + "/posts/risk-first/\" />")
                .contains("<meta property=\"og:type\" content=\"article\" />")
                .contains("<meta property=\"og:site_name\" content=\"EdgeFromZero\" />")
                .contains("<meta name=\"twitter:card\" content=\"summary_large_image\" />")
                .contains("<link rel=\"canonical\" href=\"" + BASE + "/posts/risk-first/\" />");
        assertThat(html.indexOf("twitter:card")).isLessThan(html.indexOf("</head>"));
        assertThat(html.indexOf("rel=\"canonical\"")).isLessThan(html.indexOf("</head>"));
        assertThat(html.indexOf("og:title")).isGreaterThan(html.indexOf("/assets/index-abc.js"));
    }

    @Test
    void writeInto_leavesEveryOtherByteUnchanged() {
        var tags = new OpenGraphTags("T", "D", BASE + "/og-default.png", null, BASE + "/forum/t/1/t", "S");

        var html = tags.writeInto(SHELL);

        var headEnd = SHELL.indexOf("</head>");
        assertThat(html).startsWith(SHELL.substring(0, SHELL.indexOf("<title>")));
        assertThat(html).endsWith(SHELL.substring(headEnd));
        var between = SHELL.substring(SHELL.indexOf("</title>") + 8, SHELL.indexOf("<meta name=\"description\""));
        assertThat(html).contains("<title>T · S</title>" + between + "<meta name=\"description\" content=\"D\" />");
        assertThat(html).contains("/assets/index-abc.js\"></script>\n  ");
    }

    @Test
    void writeInto_templateWithoutTitleOrDescription_insertsBoth() {
        var shell = "<html><head><meta charset=\"UTF-8\"></HEAD><body></body></html>";
        var tags = new OpenGraphTags("T", "D", BASE + "/og-default.png", null, BASE + "/posts/t/", "S");

        var html = tags.writeInto(shell);

        assertThat(html)
                .startsWith("<html><head><meta charset=\"UTF-8\"><title>T · S</title>\n  "
                        + "<meta name=\"description\" content=\"D\" />")
                .endsWith("</HEAD><body></body></html>")
                .doesNotContain("og:image:alt");
    }

    @Test
    void writeInto_markupInEveryValue_isEscapedEverywhere() {
        var evil = "<script>alert(1)</script>\"'&";
        var tags = new OpenGraphTags(evil, evil, BASE + "/x?a=1&b=\"2\"", evil, BASE + "/p\"><script>", evil);

        var html = tags.writeInto(SHELL);

        assertThat(html).doesNotContain("<script>alert").doesNotContain("\"><script>");
        var escaped = "&lt;script&gt;alert(1)&lt;/script&gt;&quot;&#39;&amp;";
        assertThat(html)
                .contains("<title>" + escaped + " · " + escaped + "</title>")
                .contains("<meta name=\"description\" content=\"" + escaped + "\" />")
                .contains("<meta property=\"og:title\" content=\"" + escaped + "\" />")
                .contains("<meta property=\"og:description\" content=\"" + escaped + "\" />")
                .contains("<meta property=\"og:image\" content=\"" + BASE + "/x?a=1&amp;b=&quot;2&quot;\" />")
                .contains("<meta property=\"og:image:alt\" content=\"" + escaped + "\" />")
                .contains("<meta property=\"og:url\" content=\"" + BASE + "/p&quot;&gt;&lt;script&gt;\" />")
                .contains("<meta property=\"og:site_name\" content=\"" + escaped + "\" />")
                .contains("<link rel=\"canonical\" href=\"" + BASE + "/p&quot;&gt;&lt;script&gt;\" />");
    }

    @Test
    void writeInto_valueWithDollarAndBackslash_isWrittenLiterally() {
        var tags = new OpenGraphTags("Cost $1 \\n", "D", BASE + "/og-default.png", null, BASE + "/posts/t/", "S");

        assertThat(tags.writeInto(SHELL)).contains("<title>Cost $1 \\n · S</title>");
    }

    @Test
    void writeInto_withoutHeadEnd_isRefused() {
        var tags = new OpenGraphTags("T", "D", "i", null, "u", "S");

        assertThatThrownBy(() -> tags.writeInto("<html><body></body></html>"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void writeInto_templateWithACanonicalLink_replacesItOnce() {
        var shell = SHELL.replace("</head>", "<link href=\"https://old.test/x\" rel='canonical'>\n  </head>");
        var tags = new OpenGraphTags("T", "D", BASE + "/og-default.png", null, BASE + "/posts/t/", "S");

        var html = tags.writeInto(shell);

        assertThat(html)
                .doesNotContain("old.test")
                .contains("<link rel=\"canonical\" href=\"" + BASE + "/posts/t/\" />");
        assertThat(html.split("canonical", -1)).hasSize(2);
    }

    @Test
    void forPage_listPage_usesTitleWithSiteNameDefaultImageWebsiteTypeAndCanonicalPath() {
        var tags = OpenGraphTags.forPage("All posts", "All  posts\n on Site.", "/posts/", "Site", BASE);

        assertThat(tags)
                .isEqualTo(new OpenGraphTags(
                        "All posts",
                        "All posts · Site",
                        "All posts on Site.",
                        BASE + "/og-default.png",
                        null,
                        BASE + "/posts/",
                        "website",
                        "Site"));
        assertThat(tags.writeInto(SHELL))
                .contains("<title>All posts · Site</title>")
                .contains("<meta property=\"og:type\" content=\"website\" />")
                .contains("<link rel=\"canonical\" href=\"" + BASE + "/posts/\" />")
                .doesNotContain("og:image:alt");
    }

    @Test
    void forPage_homePage_isTheSiteNameAlone() {
        var tags = OpenGraphTags.forPage(null, "What the site is about.", "/", "Site", BASE);

        assertThat(tags.writeInto(SHELL))
                .contains("<title>Site</title>")
                .contains("<meta property=\"og:title\" content=\"Site\" />")
                .contains("<meta name=\"description\" content=\"What the site is about.\" />")
                .contains("<meta property=\"og:url\" content=\"" + BASE + "/\" />")
                .contains("<link rel=\"canonical\" href=\"" + BASE + "/\" />");
    }

    @Test
    void forPage_longDescription_isNotCut() {
        var description = "word ".repeat(80).strip();

        assertThat(OpenGraphTags.forPage("S", description, "/series/s/", "Site", BASE)
                        .description())
                .isEqualTo(description);
    }
}
