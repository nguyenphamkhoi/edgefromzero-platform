package com.edgefromzero.forum.antispam.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PostMediaTest {

    @Test
    void of_sanitizedBody_countsLinksImagesAndVideos() {
        var media =
                PostMedia.of("<p><a href=\"https://a.example\" rel=\"nofollow\">a</a> <a href=\"mailto:x@example.com\">"
                        + "m</a></p><img src=\"/media/forum/2026/abc-1.png\" alt=\"\"><div data-youtube-id=\"dQw4w9WgXcQ\">"
                        + "</div><a>no href</a>");

        assertThat(media.links()).isEqualTo(2);
        assertThat(media.images()).isEqualTo(1);
        assertThat(media.videos()).isEqualTo(1);
        assertThat(media.imageKeys()).containsExactly("public/forum/2026/abc-1.png");
        assertThat(media.foreignImages()).isFalse();
    }

    @Test
    void of_mentionLinks_areNotCounted() {
        var media = PostMedia.of("<p><a data-mention=\"\" href=\"/members/ada\" rel=\"nofollow ugc\">@ada</a> see"
                + " <a href=\"https://a.example\">a</a></p>");

        assertThat(media.links()).isEqualTo(1);
    }

    @Test
    void of_anotherModulesImage_isForeign() {
        var media = PostMedia.of("<p>x</p><img src=\"/media/content/2026/abc.png\">");

        assertThat(media.images()).isEqualTo(1);
        assertThat(media.imageKeys()).isEmpty();
        assertThat(media.foreignImages()).isTrue();
    }

    @Test
    void of_emptyOrNull_holdsNothing() {
        assertThat(PostMedia.of(null).links()).isZero();
        assertThat(PostMedia.of("").images()).isZero();
        assertThat(PostMedia.of("<p>plain</p>").videos()).isZero();
    }
}
