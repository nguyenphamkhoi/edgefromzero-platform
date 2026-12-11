package com.edgefromzero.journal.image.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/**
 * The JSON request bodies of the Trade image endpoints (JRN-06 §2). The stage is a string, so an unknown value is
 * {@code 400 VALIDATION_FAILED} like every other field error; the link's form ({@code 400 TRADINGVIEW_LINK_INVALID})
 * and the caption's 200 characters are checked by the domain, the sizes here only bound the request.
 */
final class TradeImageRequests {

    private TradeImageRequests() {}

    /** A TradingView snapshot link, {@code https://www.tradingview.com/x/<id>/}. */
    record AddTradeImageLinkRequest(
            @NotNull @Size(max = 200) String url,

            @NotNull @Schema(allowableValues = {"BEFORE_ENTRY", "AT_ENTRY", "AT_EXIT", "REVIEW"})
            String stage,

            @Nullable @Size(max = 400) String caption) {}

    /** The new stage and caption; a blank caption removes it. */
    record UpdateTradeImageRequest(
            @NotNull @Schema(allowableValues = {"BEFORE_ENTRY", "AT_ENTRY", "AT_EXIT", "REVIEW"})
            String stage,

            @Nullable @Size(max = 400) String caption) {}
}
