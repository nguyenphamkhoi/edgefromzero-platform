package com.edgefromzero.content.redirect.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RedirectPathTest {

    @Test
    void parse_withOrWithoutTrailingSlash_isTheCanonicalPath() {
        assertThat(RedirectPath.parse("/posts/old-name/").value()).isEqualTo("/posts/old-name/");
        assertThat(RedirectPath.parse("/posts/old-name").value()).isEqualTo("/posts/old-name/");
        assertThat(RedirectPath.parse("  /posts/a1  ").value()).isEqualTo("/posts/a1/");
    }

    @Test
    void parse_notAPostPath_isRefused() {
        for (var raw : new String[] {
            "",
            "   ",
            "/posts/",
            "/posts//",
            "/posts/Old/",
            "/posts/old--name/",
            "/posts/-old/",
            "/posts/a/b/",
            "/blog/old/",
            "posts/old/",
            "https://evil.example/posts/old/",
            "//evil.example/posts/old/",
            "/posts/old/?x=1"
        }) {
            assertThatThrownBy(() -> RedirectPath.parse(raw)).as(raw).isInstanceOf(RedirectRejectedException.class);
        }
        assertThatThrownBy(() -> RedirectPath.parse(null)).isInstanceOf(RedirectRejectedException.class);
    }

    @Test
    void parse_longerThan100_isRefused() {
        var slug = new char[93];
        Arrays.fill(slug, 'a');
        var path = "/posts/" + new String(slug) + "/"; // 101 characters

        assertThat(RedirectPath.tryParse(path)).isEmpty();
        assertThat(RedirectPath.tryParse(path.substring(0, 99) + "/")).isPresent();
    }

    @Test
    void ofSlug_andSlug_roundTrip() {
        var path = RedirectPath.ofSlug("risk-of-ruin");

        assertThat(path.value()).isEqualTo("/posts/risk-of-ruin/");
        assertThat(path.slug()).isEqualTo("risk-of-ruin");
        assertThat(path).hasToString("/posts/risk-of-ruin/");
    }

    @Test
    void constructor_nonCanonical_isRefused() {
        assertThatThrownBy(() -> new RedirectPath("/posts/a")).isInstanceOf(RedirectRejectedException.class);
        assertThatThrownBy(() -> RedirectPath.ofSlug("Bad Slug")).isInstanceOf(RedirectRejectedException.class);
    }
}
