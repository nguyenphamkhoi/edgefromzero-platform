package com.edgefromzero.forum.reaction.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** The kind of Reaction to add or take back. */
public record ToggleReactionRequest(
        // A string, so an unknown kind is 400 VALIDATION_FAILED like every other field error.
        @NotNull
        @Pattern(regexp = "thumbs_up|heart|target|bulb|laugh")
        @Schema(allowableValues = {"thumbs_up", "heart", "target", "bulb", "laugh"})
        String kind) {}
