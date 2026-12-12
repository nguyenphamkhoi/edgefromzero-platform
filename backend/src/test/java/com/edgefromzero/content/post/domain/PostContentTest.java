package com.edgefromzero.content.post.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PostContentTest {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    private static PostContent article(String title) {
        return PostContent.of(title, EXCERPT, "article", null, null, null, null, null);
    }

    @Test
    void of_validArticle_isTrimmedAndKeepsOptionalFieldsNull() {
        var content = PostContent.of("  A title  ", "  " + EXCERPT + " ", "article", "ignored", " ", "", null, null);

        assertThat(content.title()).isEqualTo("A title");
        assertThat(content.excerpt()).isEqualTo(EXCERPT);
        assertThat(content.kind()).isEqualTo(PostKind.ARTICLE);
        assertThat(content.errorText()).isNull();
        assertThat(content.youtubeId()).isNull();
        assertThat(content.repoRef()).isNull();
    }

    @Test
    void of_titleBlankOrOver70_isRejected() {
        assertThatThrownBy(() -> article("   ")).isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> article(null)).isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> article("t".repeat(71))).isInstanceOf(PostRejectedException.class);
        assertThat(article("t".repeat(70)).title()).hasSize(70);
    }

    @Test
    void of_titleLimit_countsCharactersNotUtf16Units() {
        var emoji = "😀".repeat(70);

        assertThat(article(emoji).title()).isEqualTo(emoji);
    }

    @Test
    void of_excerptOutside50To160_isRejected() {
        assertThatThrownBy(() -> PostContent.of("T", "e".repeat(49), "article", null, null, null, null, null))
                .isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> PostContent.of("T", "e".repeat(161), "article", null, null, null, null, null))
                .isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> PostContent.of("T", null, "article", null, null, null, null, null))
                .isInstanceOf(PostRejectedException.class);
        assertThat(PostContent.of("T", "e".repeat(50), "article", null, null, null, null, null))
                .isNotNull();
        assertThat(PostContent.of("T", "e".repeat(160), "article", null, null, null, null, null))
                .isNotNull();
    }

    @Test
    void of_unknownKind_isRejected() {
        assertThatThrownBy(() -> PostContent.of("T", EXCERPT, "essay", null, null, null, null, null))
                .isInstanceOf(PostRejectedException.class)
                .hasMessageContaining("kind");
    }

    @Test
    void of_gotchaWithoutErrorText_isRejected() {
        assertThatThrownBy(() -> PostContent.of("T", EXCERPT, "gotcha", "  ", null, null, null, null))
                .isInstanceOf(PostRejectedException.class)
                .hasMessageContaining("errorText");
    }

    @Test
    void of_gotcha_keepsErrorTextUpTo200() {
        var content = PostContent.of("T", EXCERPT, "gotcha", " TypeError: x ", null, null, null, null);

        assertThat(content.errorText()).isEqualTo("TypeError: x");
        assertThatThrownBy(() -> PostContent.of("T", EXCERPT, "gotcha", "e".repeat(201), null, null, null, null))
                .isInstanceOf(PostRejectedException.class);
    }

    @Test
    void of_showNotes_clearsErrorText() {
        assertThat(PostContent.of("T", EXCERPT, "show-notes", "error", null, null, null, null)
                        .errorText())
                .isNull();
    }

    @Test
    void of_youtubeId_mustBe11AllowedCharacters() {
        assertThat(PostContent.of("T", EXCERPT, "article", null, "dQw4w9WgXcQ", null, null, null)
                        .youtubeId())
                .isEqualTo("dQw4w9WgXcQ");
        assertThatThrownBy(() -> PostContent.of("T", EXCERPT, "article", null, "dQw4w9WgXc", null, null, null))
                .isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> PostContent.of("T", EXCERPT, "article", null, "dQw4w9WgXc!", null, null, null))
                .isInstanceOf(PostRejectedException.class);
    }

    @Test
    void of_repoRef_allowsGitTagCharactersUpTo100() {
        assertThat(PostContent.of("T", EXCERPT, "article", null, null, "v1.2.0/part_3-b", null, null)
                        .repoRef())
                .isEqualTo("v1.2.0/part_3-b");
        assertThatThrownBy(() -> PostContent.of("T", EXCERPT, "article", null, null, "v1 2", null, null))
                .isInstanceOf(PostRejectedException.class);
        assertThatThrownBy(() -> PostContent.of("T", EXCERPT, "article", null, null, "v".repeat(101), null, null))
                .isInstanceOf(PostRejectedException.class);
    }

    @Test
    void of_coverWithoutAlt_isRejected_altWithoutCoverIsDropped() {
        assertThatThrownBy(() -> PostContent.of("T", EXCERPT, "article", null, null, null, "public/content/x.png", " "))
                .isInstanceOf(PostRejectedException.class)
                .hasMessageContaining("alt");
        assertThatThrownBy(() -> PostContent.of(
                        "T", EXCERPT, "article", null, null, null, "public/content/x.png", "a".repeat(201)))
                .isInstanceOf(PostRejectedException.class);
        assertThat(PostContent.of("T", EXCERPT, "article", null, null, null, null, "Alt")
                        .coverAlt())
                .isNull();
    }

    @Test
    void displayTitle_gotcha_isTheErrorTextAndTheTitleOtherwise() {
        var gotcha = PostContent.of("A title", EXCERPT, "gotcha", "KeyError: 'close'", null, null, null, null);

        assertThat(gotcha.displayTitle()).isEqualTo("KeyError: 'close'");
        assertThat(article("A title").displayTitle()).isEqualTo("A title");
    }
}
