package com.edgefromzero.content.post.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class BodyImagesTest {

    @Test
    void altMissing_imageWithoutAltOrBlankAlt_isTrue() {
        assertThat(BodyImages.altMissing("<p><img src=\"/media/content/2026/a.png\"></p>"))
                .isTrue();
        assertThat(BodyImages.altMissing("<img src=\"/media/content/2026/a.png\" alt=\"  \">"))
                .isTrue();
        assertThat(BodyImages.altMissing("<IMG SRC=\"/media/content/2026/a.png\">"))
                .isTrue();
    }

    @Test
    void altMissing_everyImageHasAlt_orNoImage_isFalse() {
        assertThat(BodyImages.altMissing("<img src=\"/media/content/2026/a.png\" alt=\"Chart\">"))
                .isFalse();
        assertThat(BodyImages.altMissing("<p>No image</p>")).isFalse();
        assertThat(BodyImages.altMissing(null)).isFalse();
    }

    @Test
    void requireOnlyPostImages_outsideOrOtherModuleOrTraversal_isRejected() {
        for (var src : new String[] {
            "https://example.com/a.png",
            "/media/forum/2026/a.png",
            "/media/content/../identity/a.png",
            "/media/content/2026/a.gif",
            ""
        }) {
            assertThatThrownBy(() -> BodyImages.requireOnlyPostImages("<img src=\"" + src + "\" alt=\"a\">"))
                    .as(src)
                    .isInstanceOf(PostRejectedException.class);
        }
    }

    @Test
    void requireOnlyPostImages_postImages_pass() {
        assertThatCode(() -> BodyImages.requireOnlyPostImages(
                        "<p>a</p><img src=\"/media/content/2026/0193-a.jpg\"><img src=\"/media/content/2026/b.png\">"))
                .doesNotThrowAnyException();
    }

    @Test
    void keys_mapsUrlsToStorageKeysOnce() {
        var html = "<img src=\"/media/content/2026/a.png\"><img src=\"/media/content/2026/a.png\" alt=\"x\">"
                + "<img src=\"https://example.com/x.png\">";

        assertThat(BodyImages.keys(html)).containsExactly("public/content/2026/a.png");
    }
}
