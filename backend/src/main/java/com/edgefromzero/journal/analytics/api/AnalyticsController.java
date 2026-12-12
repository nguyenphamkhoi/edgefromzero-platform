package com.edgefromzero.journal.analytics.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.analytics.application.TradeAnalytics;
import com.edgefromzero.journal.trade.application.TradeFilter;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-10: the signed-in Member's Analytics of the Closed trades among those of the Trade filter (decision 11:
 * {@code accountId} may repeat; {@code from} inclusive and {@code to} exclusive, ISO-8601 instants on the entry time).
 * {@code JOURNAL_USE} and the owner are on the application method; every answer is {@code private, no-store}.
 */
@RestController
@RequestMapping("/api/v1/journal/analytics")
class AnalyticsController {

    private final TradeAnalytics analytics;

    AnalyticsController(TradeAnalytics analytics) {
        this.analytics = analytics;
    }

    @GetMapping
    AnalyticsResponse getMyAnalytics(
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
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        var filter = TradeFilter.of(accountId, instrumentId, setupId, status, tag, from, to);
        return AnalyticsResponse.of(analytics.getMyAnalytics(member(authentication), filter));
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
