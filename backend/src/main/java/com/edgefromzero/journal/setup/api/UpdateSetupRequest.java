package com.edgefromzero.journal.setup.api;

import com.edgefromzero.journal.setup.application.SetupCommand;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * Every editable field of a Setup (the limits of {@link CreateSetupRequest}), {@code active} ({@code false} retires it)
 * and the {@code version} that was read. Reordering the rules is this request with the new order.
 */
public record UpdateSetupRequest(
        @NotNull String name,
        @Nullable String description,

        @NotNull
        @ArraySchema(schema = @Schema(allowableValues = {"M1", "M5", "M15", "M30", "H1", "H4", "D1", "W1", "MN1"}))
        List<String> timeframes,

        @NotNull List<String> rules,
        @NotNull List<String> confluences,
        @NotNull Boolean active,
        @NotNull Long version) {

    SetupCommand toCommand() {
        return new SetupCommand(name, description, timeframes, rules, confluences);
    }
}
