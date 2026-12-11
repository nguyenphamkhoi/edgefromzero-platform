package com.edgefromzero.notification.newsletterissue.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IssueTextTest {

    @Test
    void subject_threeTo200PlainCharacters_isStripped() {
        assertThat(IssueText.subject("  Weekly notes  ")).isEqualTo("Weekly notes");
        assertThat(IssueText.subject("abc")).isEqualTo("abc");
        assertThat(IssueText.subject("x".repeat(200))).hasSize(200);
        assertThat(IssueText.subject("Risk < reward")).isEqualTo("Risk < reward");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ab", "  ab  ", "line\nbreak", "tab\there"})
    void subject_tooShortOrMultiline_isRejected(String subject) {
        assertThatThrownBy(() -> IssueText.subject(subject)).isInstanceOf(IssueRejectedException.class);
    }

    @Test
    void subject_null_or201Characters_isRejected() {
        assertThatThrownBy(() -> IssueText.subject(null)).isInstanceOf(IssueRejectedException.class);
        assertThatThrownBy(() -> IssueText.subject("x".repeat(201))).isInstanceOf(IssueRejectedException.class);
    }

    @Test
    void body_emptyText_isRejectedUnlessItHoldsAnImageOrVideo() {
        assertThatThrownBy(() -> IssueText.body("<p> </p>", " ")).isInstanceOf(IssueRejectedException.class);
        assertThat(IssueText.body("<p><img src=\"/media/content/p/1.png\"></p>", ""))
                .contains("img");
        assertThat(IssueText.body("<div data-youtube-id=\"dQw4w9WgXcQ\"></div>", ""))
                .contains("youtube");
    }

    @Test
    void body_over200Kilobytes_isRejected() {
        var big = "<p>" + "x".repeat(IssueText.MAX_BODY) + "</p>";
        assertThatThrownBy(() -> IssueText.body(big, "x")).isInstanceOf(IssueRejectedException.class);
    }
}
