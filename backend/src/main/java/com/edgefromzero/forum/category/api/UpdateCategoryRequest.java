package com.edgefromzero.forum.category.api;

import com.edgefromzero.forum.category.application.CategoryCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/** The editable fields of a Category and the {@code version} that was read; the Slug never changes. */
public record UpdateCategoryRequest(
        @NotNull @Size(min = 2, max = 50) String name,
        @Nullable @Size(max = 300) String description,
        @NotNull @Min(0) @Max(9999) Integer position,
        @NotNull @Pattern(regexp = "#[0-9a-fA-F]{6}") String colour,

        @NotNull @Schema(allowableValues = {"EVERYONE", "STAFF"})
        String whoCanStart,

        @NotNull Boolean qaMode,
        @NotNull Long version) {

    CategoryCommand toCommand() {
        return new CategoryCommand(name, description, position, colour, whoCanStart, qaMode);
    }
}
