package com.edgefromzero.journal.export.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.export.application.TradeCsvExport;
import com.edgefromzero.journal.trade.application.TradeFilter;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-14: the signed-in Member's Trades of the Trade filter as a CSV download. {@code JOURNAL_USE} and the owner are on
 * the application method; the headers of the file are set only once the export is allowed, so a refusal is an ordinary
 * problem answer.
 */
@RestController
class TradeExportController {

    static final String CSV = "text/csv; charset=UTF-8";

    private final TradeCsvExport export;

    TradeExportController(TradeCsvExport export) {
        this.export = export;
    }

    /**
     * The Trade filter of {@code listMyTrades} (decision 11); every status, newest entry first, at most 20 000 Trades
     * ({@code 400 EXPORT_TOO_LARGE}).
     */
    @GetMapping("/api/v1/journal/trades/export")
    @ApiResponse(
            responseCode = "200",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    void exportMyTrades(
            Authentication authentication,
            @RequestParam(required = false) @Nullable List<UUID> accountId,
            @RequestParam(required = false) @Nullable UUID instrumentId,
            @RequestParam(required = false) @Nullable UUID setupId,
            @Parameter(schema = @Schema(allowableValues = {"PLANNED", "OPEN", "CLOSED", "CANCELLED"}))
                    @RequestParam(required = false)
                    @Nullable
                    String status,
            @RequestParam(required = false) @Nullable String tag,
            @Parameter(schema = @Schema(format = "date-time")) @RequestParam(required = false) @Nullable String from,
            @Parameter(schema = @Schema(format = "date-time")) @RequestParam(required = false) @Nullable String to,
            @RequestParam(defaultValue = "false") boolean toReview,
            HttpServletResponse response) {
        var filter = TradeFilter.of(accountId, instrumentId, setupId, status, tag, from, to);
        export.exportMyTrades(member(authentication), toReview ? filter.toReviewOnly() : filter, fileName -> {
            response.setContentType(CSV);
            response.setHeader(
                    HttpHeaders.CONTENT_DISPOSITION,
                    ContentDisposition.attachment().filename(fileName).build().toString());
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return response.getOutputStream();
        });
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
