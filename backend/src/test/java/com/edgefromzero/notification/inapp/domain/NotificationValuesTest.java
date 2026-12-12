package com.edgefromzero.notification.inapp.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class NotificationValuesTest {

    @Test
    void title_shortText_isKeptOnOneLine() {
        assertThat(NotificationTitle.of("  New reply in\n\t\"Stops   and targets\"  ")
                        .value())
                .isEqualTo("New reply in \"Stops and targets\"");
    }

    @Test
    void title_exactlyTheLimit_isKept() {
        var text = "a".repeat(NotificationTitle.MAX);

        assertThat(NotificationTitle.of(text).value()).isEqualTo(text);
    }

    @Test
    void title_overTheLimit_isCutWithAnEllipsis() {
        var title = NotificationTitle.of("b".repeat(250)).value();

        assertThat(title).hasSize(NotificationTitle.MAX).endsWith(NotificationTitle.ELLIPSIS);
        assertThat(title).startsWith("b".repeat(NotificationTitle.MAX - 1));
    }

    @Test
    void title_overTheLimitWithEmoji_countsCodePointsAndNeverSplitsAPair() {
        var title = NotificationTitle.of("🚀".repeat(210)).value();

        assertThat(title.codePointCount(0, title.length())).isEqualTo(NotificationTitle.MAX);
        assertThat(title).endsWith("🚀" + NotificationTitle.ELLIPSIS);
    }

    @Test
    void title_cutAfterASpace_dropsTheTrailingSpace() {
        var title = NotificationTitle.of("c".repeat(198) + " dddd").value();

        assertThat(title).isEqualTo("c".repeat(198) + NotificationTitle.ELLIPSIS);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n\t", "\u0000\u0007"})
    void title_missingOrBlank_isRefused(String raw) {
        assertThatThrownBy(() -> NotificationTitle.of(raw)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void title_constructorOverTheLimit_isRefused() {
        assertThatThrownBy(() -> new NotificationTitle("x".repeat(201))).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/forum/t/12/stops-and-targets#reply-3", "/account/notifications?x=1&y=%2F"})
    void link_siteRelativePath_isAccepted(String path) {
        assertThat(NotificationLink.of(path).value()).isEqualTo(path);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "https://evil.example/x",
                "//evil.example/x",
                "/\\evil.example",
                "forum/t/1",
                "/forum/t 1",
                "/forum/ä",
                "/forum\n/t",
                "javascript:alert(1)",
                "\\\\evil.example"
            })
    void link_notASiteRelativePath_isRefused(String link) {
        assertThatThrownBy(() -> NotificationLink.of(link)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void link_overTheLimit_isRefused() {
        var path = "/" + "a".repeat(NotificationLink.MAX);

        assertThatThrownBy(() -> NotificationLink.of(path)).isInstanceOf(IllegalArgumentException.class);
        assertThat(NotificationLink.of(path.substring(0, NotificationLink.MAX)).value())
                .hasSize(NotificationLink.MAX);
    }

    @Test
    void ruleAlert_limitOfOne_usesTheSingular() {
        assertThat(NotificationTitle.ruleAlert("MAX_PER_DAY", 1)).isEqualTo("Rule alert: more than 1 trade today");
        assertThat(NotificationTitle.ruleAlert("AFTER_LOSS", 1))
                .isEqualTo("Rule alert: a trade within 1 minute after a loss");
        assertThat(NotificationTitle.ruleAlert("MAX_PER_DAY", 2)).isEqualTo("Rule alert: more than 2 trades today");
    }
}
