package com.edgefromzero.content.post.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReadingTimeTest {

    private static String words(int count) {
        return "word ".repeat(count);
    }

    @Test
    void minutes_nullOrBlank_isOneMinute() {
        assertThat(ReadingTime.minutes(null)).isEqualTo(1);
        assertThat(ReadingTime.minutes("  \n\t ")).isEqualTo(1);
    }

    @Test
    void minutes_fewWords_isAtLeastOneMinute() {
        assertThat(ReadingTime.minutes("A short post.")).isEqualTo(1);
    }

    @Test
    void minutes_wordsDividedBy220_roundsHalfUp() {
        assertThat(ReadingTime.minutes(words(329))).isEqualTo(1);
        assertThat(ReadingTime.minutes(words(330))).isEqualTo(2);
        assertThat(ReadingTime.minutes(words(440))).isEqualTo(2);
        assertThat(ReadingTime.minutes(words(2200))).isEqualTo(10);
    }

    @Test
    void words_anyWhitespaceRun_separatesWords() {
        assertThat(ReadingTime.words("  one\ttwo\n\nthree   four ")).isEqualTo(4);
        assertThat(ReadingTime.words("")).isZero();
    }
}
