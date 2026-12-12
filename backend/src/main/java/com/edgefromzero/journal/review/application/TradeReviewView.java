package com.edgefromzero.journal.review.application;

import com.edgefromzero.journal.mistake.application.TradeMistakeView;
import com.edgefromzero.journal.plan.domain.Emotion;
import com.edgefromzero.journal.review.domain.PlanFollowed;
import com.edgefromzero.journal.review.domain.ReviewDetails;
import com.edgefromzero.journal.review.domain.TradeReview;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The Review of a Trade as its owner reads it: every field empty and {@code reviewedAt} null when none is written; the
 * Trade's Mistakes with their cost (JRN-09) are shown either way. {@code lessonPost} is the linked Post while it is
 * published; a linked Post no longer published gives {@code lessonPost} null and {@code lessonPostUnavailable} true.
 * {@code lessonPostId} is the stored link either way, so a later save can keep it.
 */
public record TradeReviewView(
        @Nullable PlanFollowed planFollowed,
        List<TradeMistakeView> mistakes,
        List<Emotion> emotionsAfter,
        @Nullable @Schema(minimum = "1", maximum = "5") Integer emotionAfterIntensity,
        @Nullable String wentWell,
        @Nullable String lesson,
        @Nullable UUID lessonPostId,
        @Nullable LessonPostView lessonPost,
        boolean lessonPostUnavailable,
        @Nullable Instant reviewedAt) {

    /** The linked lesson Post, read through {@code content.facade.PostDirectory}. */
    public record LessonPostView(UUID id, String slug, String title) {}

    static TradeReviewView empty(List<TradeMistakeView> mistakes) {
        return new TradeReviewView(null, mistakes, List.of(), null, null, null, null, null, false, null);
    }

    static TradeReviewView of(TradeReview review, List<TradeMistakeView> mistakes, @Nullable LessonPostView post) {
        ReviewDetails details = review.details();
        return new TradeReviewView(
                details.planFollowed(),
                mistakes,
                details.emotionsAfter(),
                details.emotionAfterIntensity(),
                details.wentWell(),
                details.lesson(),
                details.lessonPostId(),
                post,
                details.lessonPostId() != null && post == null,
                review.reviewedAt());
    }
}
