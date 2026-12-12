package com.edgefromzero.forum.thread.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ThreadContentTest {

    @Test
    void of_titleWithOuterAndInnerWhiteSpace_isTrimmedAndCollapsed() {
        var content = ThreadContent.of("  Risk\n per   trade?  ", "<p>x</p>", "x");

        assertThat(content.title()).isEqualTo("Risk per trade?");
    }

    @Test
    void of_titleOfExactly10And120Characters_isAccepted() {
        assertThat(ThreadContent.of("a".repeat(10), "<p>x</p>", "x").title()).hasSize(10);
        assertThat(ThreadContent.of("a".repeat(120), "<p>x</p>", "x").title()).hasSize(120);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short one", "   nine 9  "})
    void of_titleUnder10_isRejected(String title) {
        assertThatThrownBy(() -> ThreadContent.of(title, "<p>x</p>", "x")).isInstanceOf(ThreadRejectedException.class);
    }

    @Test
    void of_titleOver120_isRejected() {
        assertThatThrownBy(() -> ThreadContent.of("a".repeat(121), "<p>x</p>", "x"))
                .isInstanceOf(ThreadRejectedException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n"})
    void of_bodyWithoutText_isRejected(String text) {
        assertThatThrownBy(() -> ThreadContent.of("A good title here", "<p></p>", text))
                .isInstanceOf(ThreadRejectedException.class);
    }

    @Test
    void slug_followsDecision15AndIsCutTo80() {
        assertThat(ThreadContent.of("What's the R-multiple of -1.5R?", "<p>x</p>", "x")
                        .slug())
                .isEqualTo("what-s-the-r-multiple-of-1-5r");
        var long80 = ThreadContent.of("word ".repeat(24), "<p>x</p>", "x").slug();
        assertThat(long80.length()).isLessThanOrEqualTo(80);
        assertThat(long80).doesNotEndWith("-").startsWith("word-word");
    }

    @Test
    void slug_titleWithoutLatinLetterOrDigit_isThread() {
        assertThat(ThreadContent.of("交易心理学的问题讨论", "<p>x</p>", "x").slug()).isEqualTo("thread");
    }
}
