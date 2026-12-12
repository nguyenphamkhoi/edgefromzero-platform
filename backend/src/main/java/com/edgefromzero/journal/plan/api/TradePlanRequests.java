package com.edgefromzero.journal.plan.api;

import com.edgefromzero.journal.plan.application.PlanCommand;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The request bodies of a Plan (JRN-05 §2 and §3): texts at most 2 000 characters of plain text, at most 20
 * confluences of 1–100 characters (a repeat is dropped), confidence and intensity 1–5, emotions from the fixed list
 * (decision 17), at most 40 checklist answers. Enumerations are strings, so an unknown value is {@code 400
 * VALIDATION_FAILED} like every other field error. Public: JRN-02's create takes {@link PlanFieldsRequest} as its
 * optional {@code plan}.
 */
public final class TradePlanRequests {

    private TradePlanRequests() {}

    /** One checklist answer with the item's text at the time (the items come from JRN-12). */
    public record ChecklistAnswerRequest(
            @NotNull @Size(min = 1, max = 80) String itemKey,
            @NotNull @Size(min = 1, max = 200) String itemText,

            @NotNull @Schema(allowableValues = {"YES", "NO", "NA"})
            String answer) {

        PlanCommand.Answer toCommand() {
            return new PlanCommand.Answer(itemKey, itemText, answer);
        }
    }

    /** The Plan's fields without its Setup: the optional {@code plan} of a Trade created by hand. */
    public record PlanFieldsRequest(
            @Nullable @Size(max = 2000) String thesis,
            @NotNull @Size(max = 20) List<@NotNull @Size(max = 100) String> confluences,
            @Nullable @Size(max = 2000) String htfContext,
            @Nullable @Size(max = 2000) String rationale,
            @Nullable @Size(max = 2000) String invalidation,
            @Nullable @Min(1) @Max(5) Integer confidence,

            @NotNull
            @Size(max = 11)
            @ArraySchema(
                    schema =
                            @Schema(
                                    allowableValues = {
                                        "CALM",
                                        "CONFIDENT",
                                        "FOCUSED",
                                        "ANXIOUS",
                                        "FEARFUL",
                                        "GREEDY",
                                        "FOMO",
                                        "FRUSTRATED",
                                        "BORED",
                                        "TIRED",
                                        "EXCITED"
                                    }))
            List<@NotNull String> emotionsBefore,

            @Nullable @Min(1) @Max(5) Integer emotionBeforeIntensity,
            @NotNull @Size(max = 40) List<@NotNull @Valid ChecklistAnswerRequest> checklist) {

        public PlanCommand toCommand() {
            return new PlanCommand(
                    thesis,
                    confluences,
                    htfContext,
                    rationale,
                    invalidation,
                    confidence,
                    emotionsBefore,
                    emotionBeforeIntensity,
                    checklist.stream().map(ChecklistAnswerRequest::toCommand).toList());
        }
    }

    /** The whole Plan of a Trade with its Setup (null clears the Trade's Setup). */
    record SaveTradePlanRequest(
            @Nullable UUID setupId,
            @Nullable @Size(max = 2000) String thesis,
            @NotNull @Size(max = 20) List<@NotNull @Size(max = 100) String> confluences,
            @Nullable @Size(max = 2000) String htfContext,
            @Nullable @Size(max = 2000) String rationale,
            @Nullable @Size(max = 2000) String invalidation,
            @Nullable @Min(1) @Max(5) Integer confidence,

            @NotNull
            @Size(max = 11)
            @ArraySchema(
                    schema =
                            @Schema(
                                    allowableValues = {
                                        "CALM",
                                        "CONFIDENT",
                                        "FOCUSED",
                                        "ANXIOUS",
                                        "FEARFUL",
                                        "GREEDY",
                                        "FOMO",
                                        "FRUSTRATED",
                                        "BORED",
                                        "TIRED",
                                        "EXCITED"
                                    }))
            List<@NotNull String> emotionsBefore,

            @Nullable @Min(1) @Max(5) Integer emotionBeforeIntensity,
            @NotNull @Size(max = 40) List<@NotNull @Valid ChecklistAnswerRequest> checklist) {

        PlanCommand toCommand() {
            return new PlanFieldsRequest(
                            thesis,
                            confluences,
                            htfContext,
                            rationale,
                            invalidation,
                            confidence,
                            emotionsBefore,
                            emotionBeforeIntensity,
                            checklist)
                    .toCommand();
        }
    }
}
