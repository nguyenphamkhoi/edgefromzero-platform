package com.edgefromzero.notification.newsletterissue.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmailBodyTest {

    private static final String SITE = "https://beta.example.test";

    @Test
    void html_relativeImageAndLink_becomeAbsolute_absoluteStaysAndNothingIsAdded() {
        var html = EmailBody.html(
                "<p><a href=\"/posts/a\">a</a> <a href=\"https://other.test/x\">b</a></p>"
                        + "<p><img src=\"/media/content/p/1.png\" alt=\"Chart\"></p>",
                SITE);

        assertThat(html)
                .contains("href=\"" + SITE + "/posts/a\"")
                .contains("href=\"https://other.test/x\"")
                .contains("src=\"" + SITE + "/media/content/p/1.png\"")
                .doesNotContain("<img src=\"https://other")
                .doesNotContain("width=\"1\"");
    }

    @Test
    void html_youtubePlaceholder_becomesAPlainLink_invalidIdIsRemoved() {
        var html = EmailBody.html(
                "<div data-youtube-id=\"dQw4w9WgXcQ\"></div><div data-youtube-id=\"bad\"></div><p>after</p>", SITE);

        assertThat(html)
                .contains("<a href=\"https://www.youtube.com/watch?v=dQw4w9WgXcQ\">Watch the video on YouTube</a>")
                .doesNotContain("data-youtube-id")
                .doesNotContain("iframe")
                .contains("<p>after</p>");
    }

    @Test
    void text_paragraphsListsAndLinks_readAsPlainText() {
        var text = EmailBody.text(
                "<h2>Title</h2><p>Read <a href=\"/posts/a\">the post</a>.</p><ul><li>one</li><li>two</li></ul>"
                        + "<p><img src=\"/media/content/p/1.png\" alt=\"Chart\"></p>",
                SITE);

        assertThat(text)
                .startsWith("Title")
                .contains("Read the post (" + SITE + "/posts/a).")
                .contains("- one")
                .contains("- two")
                .contains("[Chart]")
                .doesNotContain("<")
                .doesNotContain("\n\n\n");
    }
}
