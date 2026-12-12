package com.edgefromzero.journal.review.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.mistake.application.TradeMistakeItem;
import com.edgefromzero.journal.mistake.domain.ChosenMistake;
import com.edgefromzero.journal.mistake.domain.MistakeRejectedException;
import com.edgefromzero.journal.review.domain.ReviewDetails;
import com.edgefromzero.journal.review.domain.ReviewRejectedException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A Review as the PUT sent it, before the checks of the domain: its fields and the Trade's Mistakes with their cost. */
public record ReviewCommand(
        String planFollowed,
        List<TradeMistakeItem> mistakes,
        List<String> emotionsAfter,
        Integer emotionAfterIntensity,
        String wentWell,
        String lesson,
        UUID lessonPostId) {

    public ReviewCommand {
        mistakes = mistakes == null ? List.of() : List.copyOf(mistakes);
    }

    /**
     * The checked fields; a broken rule, also of the Mistakes' shape (at most 20, each once, cost 0–100 R), is
     * {@code 400 VALIDATION_FAILED}, so every refusal of the request comes before the Trade is looked at.
     */
    public ReviewDetails details() {
        try {
            var choices = new ArrayList<ChosenMistake>(mistakes.size());
            for (var item : mistakes) {
                choices.add(ChosenMistake.of(item.mistakeId(), item.costR()));
            }
            ChosenMistake.checked(choices);
            return ReviewDetails.of(planFollowed, emotionsAfter, emotionAfterIntensity, wentWell, lesson, lessonPostId);
        } catch (ReviewRejectedException | MistakeRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }
}
