package com.edgefromzero.journal.review.api;

import com.edgefromzero.journal.mistake.application.TradeMistakeItem;
import com.edgefromzero.journal.review.application.ReviewCommand;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The request body of a Review (JRN-08 §2 and §3): plan followed required, at most 20 Mistakes each with an optional
 * cost 0–100 R (4 decimals, a decimal string as JRN-09's), emotions after from the fixed list (decision 17) with an
 * intensity 1–5, what went well and the lesson at most 2 000 characters of plain text, an optional lesson Post.
 * Enumerations are strings, so an unknown value is {@code 400 VALIDATION_FAILED} like every other field error.
 */
final class TradeReviewRequests {

    private static final String COST = "\\d{1,3}(\\.\\d{1,4})?";

    private TradeReviewRequests() {}

    /** One Mistake of the Trade; {@code costR} absent or null when not estimated. */
    record ReviewMistakeRequest(
            @NotNull UUID mistakeId,
            @Nullable @Pattern(regexp = COST) String costR) {}

    /** The whole Review of a closed Trade; it replaces the stored one and the Trade's Mistakes. */
    record SaveTradeReviewRequest(
            @NotNull @Schema(allowableValues = {"YES", "PARTLY", "NO"})
            String planFollowed,

            @NotNull @Size(max = 20) List<@Valid @NotNull ReviewMistakeRequest> mistakes,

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
            List<@NotNull String> emotionsAfter,

            @Nullable @Min(1) @Max(5) Integer emotionAfterIntensity,
            @Nullable @Size(max = 2000) String wentWell,
            @Nullable @Size(max = 2000) String lesson,
            @Nullable UUID lessonPostId) {

        ReviewCommand toCommand() {
            return new ReviewCommand(
                    planFollowed,
                    mistakes.stream()
                            .map(item -> new TradeMistakeItem(item.mistakeId(), item.costR()))
                            .toList(),
                    emotionsAfter,
                    emotionAfterIntensity,
                    wentWell,
                    lesson,
                    lessonPostId);
        }
    }
}
