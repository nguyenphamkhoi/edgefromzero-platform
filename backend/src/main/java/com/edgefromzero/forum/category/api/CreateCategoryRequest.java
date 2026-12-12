package com.edgefromzero.forum.category.api;

import com.edgefromzero.forum.category.application.CategoryCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/** A new Category. The limits here are the API's contract; the domain checks them again (trimmed, in characters). */
public record CreateCategoryRequest(
        @NotNull @Size(min = 2, max = 50) String name,

        @NotNull @Size(min = 2, max = 40) @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*")
        String slug,

        @Nullable @Size(max = 300) String description,
        @NotNull @Min(0) @Max(9999) Integer position,
        @NotNull @Pattern(regexp = "#[0-9a-fA-F]{6}") String colour,

        // A string, so an unknown value is 400 VALIDATION_FAILED like every other field error.
        @NotNull @Schema(allowableValues = {"EVERYONE", "STAFF"})
        String whoCanStart,

        @NotNull Boolean qaMode) {

    CategoryCommand toCommand() {
        return new CategoryCommand(name, description, position, colour, whoCanStart, qaMode);
    }
}
