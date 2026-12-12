package com.edgefromzero.journal.instrument.api;

import com.edgefromzero.journal.instrument.application.InstrumentCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * A new Instrument. The limits here are the API's contract; the domain checks them again (greater than 0). Sizes and
 * values are decimal strings, never floating-point numbers; the tick value is in the account currency.
 */
record InstrumentRequest(
        @NotNull @Pattern(regexp = "[A-Za-z0-9._-]{1,20}") String symbol,

        @NotNull @Pattern(regexp = "\\d{1,12}(\\.\\d{1,8})?") @Schema(example = "100")
        String contractSize,

        @NotNull @Pattern(regexp = "\\d{1,12}(\\.\\d{1,8})?") @Schema(example = "0.01")
        String tickSize,

        @NotNull @Pattern(regexp = "\\d{1,15}(\\.\\d{1,4})?") @Schema(example = "1")
        String tickValue,

        @NotNull @Min(0) @Max(8) Integer digits,
        @NotNull @Pattern(regexp = "[A-Z]{3}") String quoteCurrency) {

    InstrumentCommand toCommand() {
        return new InstrumentCommand(symbol, contractSize, tickSize, tickValue, digits, quoteCurrency);
    }
}
