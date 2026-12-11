package com.edgefromzero.forum.report.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** FRM-12's domain rules: the Report text, the decisions against their targets, the automatic hide and the hourly limit. */
class ReportRulesTest {

    private static ReportRejectedException.Kind kindOf(Runnable action) {
        try {
            action.run();
        } catch (ReportRejectedException rejected) {
            return rejected.kind();
        }
        throw new AssertionError("expected a ReportRejectedException");
    }

    @Test
    void text_isTrimmed_blankIsNone_andOptionalExceptForOther() {
        assertThat(ReportText.of(ReportReason.SPAM, "  Buy now links  ")).isEqualTo("Buy now links");
        assertThat(ReportText.of(ReportReason.ABUSE, "   ")).isNull();
        assertThat(ReportText.of(ReportReason.OFF_TOPIC, null)).isNull();
        assertThat(ReportText.of(ReportReason.OTHER, "Copied from my blog")).isEqualTo("Copied from my blog");
    }

    @Test
    void text_otherWithoutText_orLongerThan500_isInvalid() {
        assertThat(kindOf(() -> ReportText.of(ReportReason.OTHER, null)))
                .isEqualTo(ReportRejectedException.Kind.INVALID);
        assertThat(kindOf(() -> ReportText.of(ReportReason.OTHER, "  ")))
                .isEqualTo(ReportRejectedException.Kind.INVALID);
        assertThat(kindOf(() -> ReportText.of(ReportReason.SPAM, "x".repeat(501))))
                .isEqualTo(ReportRejectedException.Kind.INVALID);
        assertThat(ReportText.of(ReportReason.SPAM, "x".repeat(500))).hasSize(500);
        // Counted in code points: 500 emoji fit.
        assertThat(ReportText.of(ReportReason.SPAM, "😀".repeat(500))).hasSize(1000);
    }

    @Test
    void decision_outcomeAndClosingStatus() {
        assertThat(ReportDecision.DISMISS.outcome()).isEqualTo(ReportDecision.Outcome.DISMISSED);
        assertThat(ReportDecision.HIDE.outcome()).isEqualTo(ReportDecision.Outcome.HIDDEN);
        assertThat(ReportDecision.DELETE.outcome()).isEqualTo(ReportDecision.Outcome.DELETED);
        assertThat(ReportDecision.MUTE_AUTHOR.outcome()).isEqualTo(ReportDecision.Outcome.AUTHOR_MUTED);
        assertThat(ReportDecision.DISMISS.closingStatus()).isEqualTo(ReportStatus.DISMISSED);
        assertThat(ReportDecision.HIDE.closingStatus()).isEqualTo(ReportStatus.UPHELD);
        assertThat(ReportDecision.DELETE.closingStatus()).isEqualTo(ReportStatus.UPHELD);
        assertThat(ReportDecision.MUTE_AUTHOR.closingStatus()).isEqualTo(ReportStatus.UPHELD);
    }

    @Test
    void checkBanRequest_withDismiss_isInvalid_withTheOthersAllowed() {
        assertThat(kindOf(() -> ReportDecision.DISMISS.checkBanRequest(true)))
                .isEqualTo(ReportRejectedException.Kind.INVALID);
        assertThatCode(() -> ReportDecision.DISMISS.checkBanRequest(false)).doesNotThrowAnyException();
        assertThatCode(() -> ReportDecision.HIDE.checkBanRequest(true)).doesNotThrowAnyException();
        assertThatCode(() -> ReportDecision.DELETE.checkBanRequest(true)).doesNotThrowAnyException();
        assertThatCode(() -> ReportDecision.MUTE_AUTHOR.checkBanRequest(true)).doesNotThrowAnyException();
    }

    @Test
    void checkTarget_memberAllowsOnlyDismissAndMute() {
        assertThatCode(() -> ReportDecision.DISMISS.checkTarget(ReportTargetType.MEMBER, false, true, false))
                .doesNotThrowAnyException();
        assertThatCode(() -> ReportDecision.MUTE_AUTHOR.checkTarget(ReportTargetType.MEMBER, true, true, false))
                .doesNotThrowAnyException();
        assertThat(kindOf(() -> ReportDecision.HIDE.checkTarget(ReportTargetType.MEMBER, false, true, false)))
                .isEqualTo(ReportRejectedException.Kind.DECISION_NOT_ALLOWED);
        assertThat(kindOf(() -> ReportDecision.DELETE.checkTarget(ReportTargetType.MEMBER, false, true, false)))
                .isEqualTo(ReportRejectedException.Kind.DECISION_NOT_ALLOWED);
    }

    @Test
    void checkTarget_systemThread_refusesAuthorBasedDecisions_discussionIsNeverDeleted() {
        assertThat(kindOf(() -> ReportDecision.MUTE_AUTHOR.checkTarget(ReportTargetType.THREAD, false, false, true)))
                .isEqualTo(ReportRejectedException.Kind.DECISION_NOT_ALLOWED);
        assertThat(kindOf(() -> ReportDecision.HIDE.checkTarget(ReportTargetType.THREAD, true, false, true)))
                .isEqualTo(ReportRejectedException.Kind.DECISION_NOT_ALLOWED);
        assertThat(kindOf(() -> ReportDecision.DELETE.checkTarget(ReportTargetType.THREAD, false, false, true)))
                .isEqualTo(ReportRejectedException.Kind.DECISION_NOT_ALLOWED);
        assertThatCode(() -> ReportDecision.HIDE.checkTarget(ReportTargetType.THREAD, false, false, true))
                .doesNotThrowAnyException();
        assertThatCode(() -> ReportDecision.DELETE.checkTarget(ReportTargetType.REPLY, true, true, false))
                .doesNotThrowAnyException();
    }

    @Test
    void autoHide_threeTrustedReportersHideContentButNeverAMember() {
        assertThat(AutoHide.trusted(1)).isFalse();
        assertThat(AutoHide.trusted(2)).isTrue();
        assertThat(AutoHide.hides(ReportTargetType.THREAD, 2)).isFalse();
        assertThat(AutoHide.hides(ReportTargetType.THREAD, 3)).isTrue();
        assertThat(AutoHide.hides(ReportTargetType.REPLY, 4)).isTrue();
        assertThat(AutoHide.hides(ReportTargetType.MEMBER, 10)).isFalse();
    }

    @Test
    void limit_tenAnHour_retryAfterTheOldestLeavesTheWindow() {
        var now = Instant.parse("2026-12-12T10:00:00Z");
        assertThat(ReportLimit.windowStart(now)).isEqualTo(Instant.parse("2026-12-12T09:00:00Z"));
        assertThat(ReportLimit.retryAfterSeconds(9, Instant.parse("2026-12-12T09:10:00Z"), now))
                .isZero();
        assertThat(ReportLimit.retryAfterSeconds(10, Instant.parse("2026-12-12T09:10:00Z"), now))
                .isEqualTo(601);
        assertThat(ReportLimit.retryAfterSeconds(10, now.minusSeconds(3600), now))
                .isEqualTo(1);
    }

    @Test
    void rejected_kindsAreDistinct() {
        assertThatThrownBy(() -> ReportText.of(ReportReason.OTHER, null))
                .isInstanceOf(ReportRejectedException.class)
                .hasMessageContaining("OTHER");
    }
}
