package com.edgefromzero.journal.plan.application;

import com.edgefromzero.journal.plan.domain.ChecklistAnswer;
import com.edgefromzero.journal.plan.domain.Emotion;
import com.edgefromzero.journal.plan.domain.PlanDetails;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The Plan of a Trade as its owner reads it; every field empty when none is written. {@code setupId} is the Trade's
 * Setup; {@code complete} is true when thesis, invalidation and confidence are set (decision 16).
 */
public record TradePlanView(
        @Nullable UUID setupId,
        @Nullable String thesis,
        List<String> confluences,
        @Nullable String htfContext,
        @Nullable String rationale,
        @Nullable String invalidation,
        @Nullable @Schema(minimum = "1", maximum = "5") Integer confidence,
        List<Emotion> emotionsBefore,
        @Nullable @Schema(minimum = "1", maximum = "5") Integer emotionBeforeIntensity,
        List<ChecklistAnswerView> checklist,
        boolean complete) {

    /** One stored checklist answer with the item's text at the time. */
    public record ChecklistAnswerView(
            String itemKey,
            String itemText,
            @Schema(allowableValues = {"YES", "NO", "NA"}) String answer) {

        static ChecklistAnswerView of(ChecklistAnswer answer) {
            return new ChecklistAnswerView(
                    answer.itemKey(), answer.itemText(), answer.answer().name());
        }
    }

    public static TradePlanView of(UUID setupId, PlanDetails details) {
        return new TradePlanView(
                setupId,
                details.thesis(),
                details.confluences(),
                details.htfContext(),
                details.rationale(),
                details.invalidation(),
                details.confidence(),
                details.emotionsBefore(),
                details.emotionBeforeIntensity(),
                details.checklist().stream().map(ChecklistAnswerView::of).toList(),
                details.complete());
    }
}
