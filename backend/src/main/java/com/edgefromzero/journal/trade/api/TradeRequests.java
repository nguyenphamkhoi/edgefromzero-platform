package com.edgefromzero.journal.trade.api;

import com.edgefromzero.journal.plan.api.TradePlanRequests.PlanFieldsRequest;
import com.edgefromzero.journal.trade.application.TradeCommand;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The request bodies of the Trade endpoints (JRN-02 §2). Prices, sizes and money are decimal strings, never
 * floating-point numbers: a price at most 12 digits and 8 decimals (the domain then allows only the Instrument's
 * digits), a size at most 10 digits and 4 decimals, money signed with at most 15 digits and 4 decimals. Enumerations are
 * strings, so an unknown value is {@code 400 VALIDATION_FAILED} like every other field error.
 */
final class TradeRequests {

    static final String PRICE = "\\d{1,12}(\\.\\d{1,8})?";
    static final String SIZE = "\\d{1,10}(\\.\\d{1,4})?";
    static final String SIGNED_SIZE = "-?\\d{1,10}(\\.\\d{1,4})?";
    static final String MONEY = "-?\\d{1,15}(\\.\\d{1,4})?";

    private TradeRequests() {}

    /** The plan's prices and size; a planned Trade needs entry, SL and size. */
    record PlannedLevelsRequest(
            @Nullable @Pattern(regexp = PRICE) String entry,
            @Nullable @Pattern(regexp = PRICE) String sl,
            @Nullable @Pattern(regexp = PRICE) String tp,
            @Nullable @Pattern(regexp = SIZE) String size) {

        static TradeCommand.Planned toCommand(PlannedLevelsRequest planned) {
            return planned == null
                    ? null
                    : new TradeCommand.Planned(planned.entry(), planned.sl(), planned.tp(), planned.size());
        }
    }

    /**
     * One (partial) exit; {@code result} only when the member types the exit's money result instead of the prices. A size
     * of 0 or less is {@code 409 TRADE_EXITS_INVALID}.
     */
    record TradeExitRequest(
            @NotNull Instant exitedAt,
            @NotNull @Pattern(regexp = PRICE) String price,
            @NotNull @Pattern(regexp = SIGNED_SIZE) String size,
            @Nullable @Pattern(regexp = MONEY) String result) {

        static List<TradeCommand.ExitCommand> toCommands(List<TradeExitRequest> exits) {
            return exits.stream()
                    .map(exit ->
                            new TradeCommand.ExitCommand(exit.exitedAt(), exit.price(), exit.size(), exit.result()))
                    .toList();
        }
    }

    /**
     * A new Trade at the stage {@code status}; the execution fields and exits only for {@code OPEN} and {@code CLOSED};
     * the optional {@code plan} (JRN-05) is stored with it, its Setup being {@code setupId}.
     */
    record CreateTradeRequest(
            @NotNull UUID accountId,
            @NotNull UUID instrumentId,
            @Nullable UUID setupId,

            @NotNull @Schema(allowableValues = {"LONG", "SHORT"})
            String direction,

            @NotNull @Schema(allowableValues = {"PLANNED", "OPEN", "CLOSED"})
            String status,

            @Nullable @Schema(allowableValues = {"M1", "M5", "M15", "M30", "H1", "H4", "D1", "W1", "MN1"})
            String timeframe,

            @Nullable @Valid PlannedLevelsRequest planned,
            @Nullable Instant openedAt,
            @Nullable @Pattern(regexp = PRICE) String entryPrice,
            @Nullable @Pattern(regexp = SIZE) String size,
            @Nullable @Pattern(regexp = PRICE) String initialSl,
            @Nullable @Pattern(regexp = PRICE) String initialTp,
            @Nullable @Pattern(regexp = PRICE) String finalSl,
            @Nullable @Pattern(regexp = PRICE) String finalTp,
            @NotNull @Size(max = 50) List<@NotNull @Valid TradeExitRequest> exits,

            @NotNull @Pattern(regexp = MONEY) @Schema(example = "-3.50")
            String commission,

            @NotNull @Pattern(regexp = MONEY) @Schema(example = "0")
            String swap,

            @NotNull @Size(max = 20) @ArraySchema(schema = @Schema(example = "breakout"))
            List<@NotNull String> tags,

            @Nullable @Valid PlanFieldsRequest plan) {

        TradeCommand toCommand() {
            return new TradeCommand(
                    accountId,
                    instrumentId,
                    setupId,
                    direction,
                    timeframe,
                    PlannedLevelsRequest.toCommand(planned),
                    openedAt,
                    entryPrice,
                    size,
                    initialSl,
                    initialTp,
                    finalSl,
                    finalTp,
                    commission,
                    swap,
                    tags);
        }
    }

    /** Every field of a Trade but its status and exits, with the {@code version} that was read. */
    record UpdateTradeRequest(
            @NotNull UUID accountId,
            @NotNull UUID instrumentId,
            @Nullable UUID setupId,

            @NotNull @Schema(allowableValues = {"LONG", "SHORT"})
            String direction,

            @Nullable @Schema(allowableValues = {"M1", "M5", "M15", "M30", "H1", "H4", "D1", "W1", "MN1"})
            String timeframe,

            @Nullable @Valid PlannedLevelsRequest planned,
            @Nullable Instant openedAt,
            @Nullable @Pattern(regexp = PRICE) String entryPrice,
            @Nullable @Pattern(regexp = SIZE) String size,
            @Nullable @Pattern(regexp = PRICE) String initialSl,
            @Nullable @Pattern(regexp = PRICE) String initialTp,
            @Nullable @Pattern(regexp = PRICE) String finalSl,
            @Nullable @Pattern(regexp = PRICE) String finalTp,
            @NotNull @Pattern(regexp = MONEY) String commission,
            @NotNull @Pattern(regexp = MONEY) String swap,
            @NotNull @Size(max = 20) List<@NotNull String> tags,
            @NotNull Long version) {

        TradeCommand toCommand() {
            return new TradeCommand(
                    accountId,
                    instrumentId,
                    setupId,
                    direction,
                    timeframe,
                    PlannedLevelsRequest.toCommand(planned),
                    openedAt,
                    entryPrice,
                    size,
                    initialSl,
                    initialTp,
                    finalSl,
                    finalTp,
                    commission,
                    swap,
                    tags);
        }
    }

    /** The entry of a planned Trade. */
    record OpenTradeRequest(
            @NotNull Instant openedAt,
            @NotNull @Pattern(regexp = PRICE) String entryPrice,
            @NotNull @Pattern(regexp = SIZE) String size,
            @Nullable @Pattern(regexp = PRICE) String initialSl,
            @Nullable @Pattern(regexp = PRICE) String initialTp,
            @NotNull Long version) {

        TradeCommand.OpenCommand toCommand() {
            return new TradeCommand.OpenCommand(openedAt, entryPrice, size, initialSl, initialTp);
        }
    }

    /** The whole new list of Exits of an open or closed Trade. */
    record ReplaceTradeExitsRequest(
            @NotNull @Size(max = 50) List<@NotNull @Valid TradeExitRequest> exits,
            @NotNull Long version) {}

    /** The {@code version} that was read. */
    record CancelTradeRequest(@NotNull Long version) {}
}
