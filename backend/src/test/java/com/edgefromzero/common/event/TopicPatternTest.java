package com.edgefromzero.common.event;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TopicPatternTest {

    @Test
    void matches_exactType_isTrue() {
        assertThat(TopicPattern.matches("identity.user.banned", "identity.user.banned"))
                .isTrue();
    }

    @Test
    void matches_differentWord_isFalse() {
        assertThat(TopicPattern.matches("identity.user.banned", "identity.user.deleted"))
                .isFalse();
    }

    @Test
    void matches_starAtTheFront_matchesExactlyOneWord() {
        assertThat(TopicPattern.matches("*.audit.recorded", "forum.audit.recorded"))
                .isTrue();
        assertThat(TopicPattern.matches("*.audit.recorded", "audit.recorded")).isFalse();
        assertThat(TopicPattern.matches("*.audit.recorded", "a.b.audit.recorded"))
                .isFalse();
    }

    @Test
    void matches_hashAtTheEnd_matchesZeroOrMoreWords() {
        assertThat(TopicPattern.matches("identity.user.#", "identity.user")).isTrue();
        assertThat(TopicPattern.matches("identity.user.#", "identity.user.banned"))
                .isTrue();
        assertThat(TopicPattern.matches("identity.user.#", "identity.user.a.b")).isTrue();
        assertThat(TopicPattern.matches("identity.user.#", "identity.export.ready"))
                .isFalse();
    }

    @Test
    void matches_hashInTheMiddle_backtracks() {
        assertThat(TopicPattern.matches("a.#.z", "a.z")).isTrue();
        assertThat(TopicPattern.matches("a.#.z", "a.b.c.z")).isTrue();
        assertThat(TopicPattern.matches("a.#.z", "a.b.c")).isFalse();
    }

    @Test
    void matches_patternLongerThanType_isFalse() {
        assertThat(TopicPattern.matches("a.b.c", "a.b")).isFalse();
        assertThat(TopicPattern.matches("a.*", "a")).isFalse();
    }
}
