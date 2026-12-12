package com.edgefromzero.journal.account.api;

import com.edgefromzero.journal.account.application.AccountCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/** Every editable field of a Trading account, its archived flag and the {@code version} that was read. */
record UpdateTradingAccountRequest(
        @NotNull @Size(min = 1, max = 50) String name,
        @Nullable @Size(max = 50) String broker,
        @NotNull @Schema(allowableValues = {"MT5", "OTHER"}) String platform,
        @NotNull @Schema(allowableValues = {"DEMO", "LIVE"}) String kind,
        @NotNull @Pattern(regexp = "[A-Z]{3}") String currency,
        @NotNull @Min(-720) @Max(840) Integer serverUtcOffsetMinutes,

        @NotNull @Pattern(regexp = "\\d{1,15}(\\.\\d{1,4})?") @Schema(example = "10000.00")
        String startingBalance,

        @NotNull Boolean archived,
        @NotNull Long version) {

    AccountCommand toCommand() {
        return new AccountCommand(name, broker, platform, kind, currency, serverUtcOffsetMinutes, startingBalance);
    }
}
