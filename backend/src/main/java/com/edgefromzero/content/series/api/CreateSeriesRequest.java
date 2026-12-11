package com.edgefromzero.content.series.api;

import com.edgefromzero.content.series.application.SeriesCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/** A new Series. {@code slug} is optional (the title's Slug when absent) and never changes afterwards. */
public record CreateSeriesRequest(
        @NotBlank @Size(max = 120) String title,
        @Nullable @Size(max = 80) String slug,
        @NotNull @Size(max = 500) String description,

        @NotNull @Schema(allowableValues = {"ongoing", "completed"})
        String status) {

    SeriesCommand toCommand() {
        return new SeriesCommand(title, slug, description, status);
    }
}
