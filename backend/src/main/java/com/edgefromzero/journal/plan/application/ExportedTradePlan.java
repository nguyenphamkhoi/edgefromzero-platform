package com.edgefromzero.journal.plan.application;

import com.edgefromzero.journal.plan.domain.Emotion;
import com.edgefromzero.journal.plan.domain.TradePlan;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A Plan in the owner's data export (decision 32): the Trade it belongs to, every field and the checklist answers. */
public record ExportedTradePlan(
        UUID tradeId,
        String thesis,
        List<String> confluences,
        String htfContext,
        String rationale,
        String invalidation,
        Integer confidence,
        List<Emotion> emotionsBefore,
        Integer emotionBeforeIntensity,
        List<TradePlanView.ChecklistAnswerView> checklist,
        Instant createdAt,
        Instant updatedAt) {

    static ExportedTradePlan of(TradePlan plan) {
        var details = plan.details();
        return new ExportedTradePlan(
                plan.tradeId(),
                details.thesis(),
                details.confluences(),
                details.htfContext(),
                details.rationale(),
                details.invalidation(),
                details.confidence(),
                details.emotionsBefore(),
                details.emotionBeforeIntensity(),
                details.checklist().stream()
                        .map(TradePlanView.ChecklistAnswerView::of)
                        .toList(),
                plan.createdAt(),
                plan.updatedAt());
    }
}
