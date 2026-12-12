package com.edgefromzero.content.series.api;

import com.edgefromzero.content.series.application.SeriesCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A Series' new title, description and status; the Slug is not editable. */
public record EditSeriesRequest(
        @NotBlank @Size(max = 120) String title,
        @NotNull @Size(max = 500) String description,

        @NotNull @Schema(allowableValues = {"ongoing", "completed"})
        String status) {

    SeriesCommand toCommand() {
        return new SeriesCommand(title, null, description, status);
    }
}
