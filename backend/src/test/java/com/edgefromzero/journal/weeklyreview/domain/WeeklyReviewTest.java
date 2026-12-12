package com.edgefromzero.journal.weeklyreview.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.journal.analytics.domain.TradeStatistics;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WeeklyReviewTest {

    private static final Instant NOW = Instant.parse("2026-12-14T06:00:00Z");
    private static final IsoWeek WEEK = new IsoWeek(2026, 50);

    private static WeekSnapshot empty() {
        return WeekSnapshot.of(TradeStatistics.of(List.of(), ZoneOffset.UTC), List.of());
    }

    private static WeeklyReview review() {
        return WeeklyReview.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                WEEK,
                WEEK.start(ZoneOffset.UTC),
                WEEK.end(ZoneOffset.UTC),
                empty(),
                NOW);
    }

    @Test
    void create_isOpenWithoutNotes() {
        var review = review();

        assertThat(review.completed()).isFalse();
        assertThat(review.notes()).isEqualTo(ReviewNotes.NONE);
        assertThat(review.version()).isZero();
        assertThat(review.createdAt()).isEqualTo(NOW);
    }

    @Test
    void edit_completeThenReopen_setsAndClearsCompletedAt() {
        var review = review();
        var later = NOW.plusSeconds(60);

        assertThat(review.edit(ReviewNotes.of("Good week", "Wait for the close"), true, later))
                .isTrue();
        assertThat(review.completedAt()).isEqualTo(later);
        assertThat(review.edit(ReviewNotes.of("Good week", "Wait for the close"), true, later.plusSeconds(60)))
                .isFalse();
        assertThat(review.completedAt()).isEqualTo(later);

        assertThat(review.edit(ReviewNotes.of("Good week", "Wait for the close"), false, later.plusSeconds(120)))
                .isTrue();
        assertThat(review.completedAt()).isNull();
        assertThat(review.updatedAt()).isEqualTo(later.plusSeconds(120));
    }

    @Test
    void edit_completedReviewChangingNotes_keepsTheFirstCompletion() {
        var review = review();
        review.edit(ReviewNotes.NONE, true, NOW);

        review.edit(ReviewNotes.of("More", null), true, NOW.plusSeconds(10));

        assertThat(review.completedAt()).isEqualTo(NOW);
        assertThat(review.notes().notes()).isEqualTo("More");
    }

    @Test
    void recompute_openReview_replacesTheSnapshot_completedOneIsRefused() {
        var review = review();
        var next = empty();

        review.recompute(next, NOW.plusSeconds(5));
        assertThat(review.snapshot()).isSameAs(next);
        assertThat(review.updatedAt()).isEqualTo(NOW.plusSeconds(5));

        review.edit(ReviewNotes.NONE, true, NOW.plusSeconds(6));
        assertThatThrownBy(() -> review.recompute(empty(), NOW.plusSeconds(7)))
                .isInstanceOf(WeeklyReviewCompletedException.class);
    }

    @Test
    void stored_raisesTheVersion() {
        var review = review();

        review.stored();

        assertThat(review.version()).isEqualTo(1);
    }

    @Test
    void reviewNotes_trimsBlankAndLongTexts() {
        assertThat(ReviewNotes.of("  Kept  ", "   ")).isEqualTo(new ReviewNotes("Kept", null));
        assertThat(ReviewNotes.of("x".repeat(ReviewNotes.TEXT_MAX), null).notes())
                .hasSize(ReviewNotes.TEXT_MAX);
        assertThatThrownBy(() -> ReviewNotes.of(null, "y".repeat(ReviewNotes.TEXT_MAX + 1)))
                .isInstanceOf(WeeklyReviewRejectedException.class)
                .hasMessageContaining("focusNextWeek");
    }
}
