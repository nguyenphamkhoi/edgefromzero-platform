package com.edgefromzero.journal.plan.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.plan.domain.ChecklistAnswer;
import com.edgefromzero.journal.plan.domain.PlanDetails;
import com.edgefromzero.journal.plan.domain.PlanRejectedException;
import java.util.List;

/**
 * The fields of a Plan as a request sent them (before the checks of the domain): the Plan tab's PUT and the optional
 * {@code plan} of a Trade created by hand (JRN-02's create). The Setup is not among them: it is the Trade's.
 */
public record PlanCommand(
        String thesis,
        List<String> confluences,
        String htfContext,
        String rationale,
        String invalidation,
        Integer confidence,
        List<String> emotionsBefore,
        Integer emotionBeforeIntensity,
        List<Answer> checklist) {

    /** One checklist answer as sent. */
    public record Answer(String itemKey, String itemText, String answer) {}

    /** The checked Plan; a broken rule is {@code 400 VALIDATION_FAILED}. */
    public PlanDetails details() {
        try {
            return PlanDetails.of(
                    thesis,
                    confluences,
                    htfContext,
                    rationale,
                    invalidation,
                    confidence,
                    emotionsBefore,
                    emotionBeforeIntensity,
                    checklist == null
                            ? List.of()
                            : checklist.stream()
                                    .map(a -> ChecklistAnswer.of(a.itemKey(), a.itemText(), a.answer()))
                                    .toList());
        } catch (PlanRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }
}
