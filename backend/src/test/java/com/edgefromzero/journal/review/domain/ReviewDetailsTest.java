package com.edgefromzero.journal.review.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.journal.plan.domain.Emotion;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReviewDetailsTest {

    @Test
    void of_trimsTexts_blankIsNone_andKeepsTheEmotionsInOrder() {
        var post = UUID.randomUUID();

        var details = ReviewDetails.of("YES", List.of("TIRED", "CALM"), 2, "  Patience ", "   ", post);

        assertThat(details.planFollowed()).isEqualTo(PlanFollowed.YES);
        assertThat(details.emotionsAfter()).containsExactly(Emotion.TIRED, Emotion.CALM);
        assertThat(details.emotionAfterIntensity()).isEqualTo(2);
        assertThat(details.wentWell()).isEqualTo("Patience");
        assertThat(details.lesson()).isNull();
        assertThat(details.lessonPostId()).isEqualTo(post);
    }

    @Test
    void of_nullLists_areEmpty() {
        var details = ReviewDetails.of("NO", null, null, null, null, null);

        assertThat(details.emotionsAfter()).isEmpty();
        assertThat(details.planFollowed()).isEqualTo(PlanFollowed.NO);
    }

    @Test
    void of_planFollowedMissingOrUnknown_isRefused() {
        assertThatThrownBy(() -> ReviewDetails.of(null, List.of(), null, null, null, null))
                .isInstanceOf(ReviewRejectedException.class);
        assertThatThrownBy(() -> ReviewDetails.of("yes", List.of(), null, null, null, null))
                .isInstanceOf(ReviewRejectedException.class);
    }

    @Test
    void of_emotions_unknownRepeatedOrWithoutIntensity_areRefused() {
        assertThatThrownBy(() -> ReviewDetails.of("YES", List.of("HAPPY"), 1, null, null, null))
                .isInstanceOf(ReviewRejectedException.class);
        assertThatThrownBy(() -> ReviewDetails.of("YES", List.of("CALM", "CALM"), 1, null, null, null))
                .isInstanceOf(ReviewRejectedException.class);
        assertThatThrownBy(() -> ReviewDetails.of("YES", List.of("CALM"), null, null, null, null))
                .isInstanceOf(ReviewRejectedException.class);
        assertThatThrownBy(() -> ReviewDetails.of("YES", List.of("CALM"), 6, null, null, null))
                .isInstanceOf(ReviewRejectedException.class);
        assertThatThrownBy(() -> ReviewDetails.of("YES", List.of(), 3, null, null, null))
                .isInstanceOf(ReviewRejectedException.class);
    }

    @Test
    void of_textOver2000Characters_isRefused_after2000IsAccepted() {
        assertThat(ReviewDetails.of("YES", List.of(), null, "x".repeat(2000), null, null)
                        .wentWell())
                .hasSize(2000);
        assertThatThrownBy(() -> ReviewDetails.of("YES", List.of(), null, null, "y".repeat(2001), null))
                .isInstanceOf(ReviewRejectedException.class);
    }

    @Test
    void written_firstSaveTakesNow_laterSaveKeepsTheReviewTime() {
        var details = ReviewDetails.of("PARTLY", List.of(), null, null, null, null);
        var first = Instant.parse("2026-12-10T09:00:00Z");
        var later = Instant.parse("2026-12-11T09:00:00Z");

        var stored = TradeReview.written(UUID.randomUUID(), UUID.randomUUID(), details, null, first);
        var again = TradeReview.written(stored.tradeId(), stored.userId(), details, stored, later);

        assertThat(stored.reviewedAt()).isEqualTo(first);
        assertThat(again.reviewedAt()).isEqualTo(first);
        assertThat(again.createdAt()).isEqualTo(first);
        assertThat(again.updatedAt()).isEqualTo(later);
    }
}
