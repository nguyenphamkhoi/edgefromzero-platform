package com.edgefromzero.journal.review.application;

import com.edgefromzero.journal.plan.domain.Emotion;
import com.edgefromzero.journal.review.domain.PlanFollowed;
import com.edgefromzero.journal.review.domain.TradeReview;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A Review in the owner's data export (decision 32): the Trade it belongs to, every field with the lesson Post's id (as
 * stored, published or not) and its times. The Review's Mistakes are in the {@code mistakes} part (JRN-09).
 */
public record ExportedTradeReview(
        UUID tradeId,
        PlanFollowed planFollowed,
        List<Emotion> emotionsAfter,
        Integer emotionAfterIntensity,
        String wentWell,
        String lesson,
        UUID lessonPostId,
        Instant reviewedAt,
        Instant createdAt,
        Instant updatedAt) {

    static ExportedTradeReview of(TradeReview review) {
        var details = review.details();
        return new ExportedTradeReview(
                review.tradeId(),
                details.planFollowed(),
                details.emotionsAfter(),
                details.emotionAfterIntensity(),
                details.wentWell(),
                details.lesson(),
                details.lessonPostId(),
                review.reviewedAt(),
                review.createdAt(),
                review.updatedAt());
    }
}
