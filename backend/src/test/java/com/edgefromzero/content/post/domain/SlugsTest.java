package com.edgefromzero.content.post.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SlugsTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "Risk Management|risk-management",
                "  --Hello, World!--  |hello-world",
                "C++ & Java 21|c-java-21",
                "Ünïcode Über|n-code-ber",
                "already-a-slug|already-a-slug",
                "MiXeD_case__x|mixed-case-x"
            })
    void of_text_followsTheOldTopicSlugRule(String text, String slug) {
        assertThat(Slugs.of(text)).isEqualTo(slug);
    }

    @Test
    void of_noLetterOrDigit_isEmpty() {
        assertThat(Slugs.of("!!! ---")).isEmpty();
    }

    @Test
    void ofTitle_longTitle_isCutTo80WithoutATrailingDash() {
        var title = "a".repeat(79) + " b and more";

        var slug = Slugs.ofTitle(title);

        assertThat(slug).isEqualTo("a".repeat(79));
        assertThat(slug).hasSizeLessThanOrEqualTo(80);
    }

    @Test
    void ofTitle_emptySlug_isRejected() {
        assertThatThrownBy(() -> Slugs.ofTitle("???")).isInstanceOf(PostRejectedException.class);
    }

    @Test
    void candidate_firstIsTheBase_thenNumberedWithinTheLimit() {
        var base = "x".repeat(80);

        assertThat(Slugs.candidate("risk", 1)).isEqualTo("risk");
        assertThat(Slugs.candidate("risk", 2)).isEqualTo("risk-2");
        assertThat(Slugs.candidate(base, 3)).isEqualTo("x".repeat(78) + "-3").hasSize(80);
        assertThat(Slugs.candidate(base, 10)).hasSize(80).endsWith("-10");
    }
}
