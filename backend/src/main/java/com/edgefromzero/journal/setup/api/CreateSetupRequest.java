package com.edgefromzero.journal.setup.api;

import com.edgefromzero.journal.setup.application.SetupCommand;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * A new Setup: name 1–60 after trimming, description at most 2 000 (plain text), one or more timeframes without
 * duplicates, rules 0–20 items of 1–200 characters in order, confluences 0–20 items of 1–100 characters.
 */
public record CreateSetupRequest(
        @NotNull String name,
        @Nullable String description,

        @NotNull
        @ArraySchema(schema = @Schema(allowableValues = {"M1", "M5", "M15", "M30", "H1", "H4", "D1", "W1", "MN1"}))
        List<String> timeframes,

        @NotNull List<String> rules,
        @NotNull List<String> confluences) {

    SetupCommand toCommand() {
        return new SetupCommand(name, description, timeframes, rules, confluences);
    }
}
