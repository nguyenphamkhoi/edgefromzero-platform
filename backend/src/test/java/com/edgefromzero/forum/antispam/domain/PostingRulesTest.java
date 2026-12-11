package com.edgefromzero.forum.antispam.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PostingRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-12T18:00:00Z");

    private static PostMedia media(int links, int images, int videos) {
        return new PostMedia(links, images, videos, Set.of(), false);
    }

    private static PostingRules level(int level, OptionalInt perDay, OptionalInt links) {
        return new PostingRules(level, perDay, links, 1, 2);
    }

    @Test
    void mediaProblem_levelZero_refusesThirdLinkImagesAndVideos() {
        var rules = level(0, OptionalInt.of(3), OptionalInt.of(2));

        assertThat(rules.mediaProblem(media(2, 0, 0))).isEmpty();
        assertThat(rules.mediaProblem(media(3, 0, 0))).contains(PostingRules.MediaProblem.TOO_MANY_LINKS);
        assertThat(rules.mediaProblem(media(0, 1, 0))).contains(PostingRules.MediaProblem.IMAGES_NOT_ALLOWED);
        assertThat(rules.mediaProblem(media(0, 0, 1))).contains(PostingRules.MediaProblem.VIDEO_NOT_ALLOWED);
    }

    @Test
    void mediaProblem_levelOne_allowsImagesNotVideos_levelTwoAllowsBoth() {
        assertThat(level(1, OptionalInt.empty(), OptionalInt.of(5)).mediaProblem(media(5, 3, 0)))
                .isEmpty();
        assertThat(level(1, OptionalInt.empty(), OptionalInt.of(5)).mediaProblem(media(0, 0, 1)))
                .contains(PostingRules.MediaProblem.VIDEO_NOT_ALLOWED);
        assertThat(level(2, OptionalInt.empty(), OptionalInt.empty()).mediaProblem(media(40, 3, 2)))
                .isEmpty();
    }

    @Test
    void waitsForApproval_onlyLevelZeroWithALink() {
        assertThat(level(0, OptionalInt.empty(), OptionalInt.of(2)).waitsForApproval(media(1, 0, 0)))
                .isTrue();
        assertThat(level(0, OptionalInt.empty(), OptionalInt.of(2)).waitsForApproval(media(0, 0, 0)))
                .isFalse();
        assertThat(level(1, OptionalInt.empty(), OptionalInt.of(5)).waitsForApproval(media(1, 0, 0)))
                .isFalse();
    }

    @Test
    void retryAfterSeconds_underTheLimit_isEmpty() {
        var rules = level(0, OptionalInt.of(3), OptionalInt.of(2));

        assertThat(rules.retryAfterSeconds(2, NOW.minusSeconds(60), NOW)).isEmpty();
        assertThat(level(3, OptionalInt.empty(), OptionalInt.empty()).retryAfterSeconds(999, NOW, NOW))
                .isEmpty();
    }

    @Test
    void retryAfterSeconds_atTheLimit_isUntilTheOldestLeavesTheWindow() {
        var rules = level(0, OptionalInt.of(3), OptionalInt.of(2));
        var oldest = NOW.minus(Duration.ofHours(23)).plusMillis(500);

        assertThat(rules.retryAfterSeconds(3, oldest, NOW)).contains(3601L);
        assertThat(rules.retryAfterSeconds(3, NOW.minus(Duration.ofHours(24)), NOW))
                .contains(1L);
    }

    @Test
    void retryAfterSeconds_zeroLimit_waitsAWholeWindow() {
        assertThat(level(0, OptionalInt.of(0), OptionalInt.of(2)).retryAfterSeconds(0, null, NOW))
                .contains(Duration.ofHours(24).toSeconds());
    }
}
