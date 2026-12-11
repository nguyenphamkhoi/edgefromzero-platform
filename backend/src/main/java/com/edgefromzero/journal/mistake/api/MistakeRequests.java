package com.edgefromzero.journal.mistake.api;

import com.edgefromzero.journal.mistake.application.TradeMistakeItem;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The request bodies of the Mistake endpoints (JRN-09 §2). The group is a string, so an unknown value is
 * {@code 400 VALIDATION_FAILED} like every other field error; a name is 2–60 characters after trimming; a cost in R is a
 * decimal string (0–100, at most 4 decimals), never a floating-point number.
 */
final class MistakeRequests {

    static final String COST = "\\d{1,3}(\\.\\d{1,4})?";

    private MistakeRequests() {}

    /** A new custom Mistake. */
    record CreateMistakeRequest(
            @NotNull @Schema(allowableValues = {"PLAN", "EXECUTION", "RISK", "PSYCHOLOGY"})
            String group,

            @NotNull String name) {}

    /** Every editable field of a Mistake; {@code retired = true} retires it, {@code false} makes it active again. */
    record UpdateMistakeRequest(
            @NotNull @Schema(allowableValues = {"PLAN", "EXECUTION", "RISK", "PSYCHOLOGY"})
            String group,

            @NotNull String name,
            @NotNull Boolean retired) {}

    /** The Mistake the source is merged into. */
    record MergeMistakeRequest(@NotNull UUID targetId) {}

    /** One Mistake on the Trade; {@code costR} absent or null when not estimated. */
    record TradeMistakeItemRequest(
            @NotNull UUID mistakeId,
            @Nullable @Pattern(regexp = COST) String costR) {}

    /** The Trade's whole set of Mistakes (at most 20, each once); an empty list removes them all. */
    record ReplaceTradeMistakesRequest(@NotNull List<@Valid @NotNull TradeMistakeItemRequest> items) {

        List<TradeMistakeItem> toItems() {
            return items.stream()
                    .map(item -> new TradeMistakeItem(item.mistakeId(), item.costR()))
                    .toList();
        }
    }
}
