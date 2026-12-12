package com.edgefromzero.journal.rule.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.rule.application.MyRuleAlerts;
import com.edgefromzero.journal.rule.application.RuleAlertPage;
import com.edgefromzero.journal.rule.application.RuleAlertSummary;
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
 * JRN-13: the signed-in Member's Rule alerts and their outcomes, of the Trades matching the Trade filter (decision 11:
 * {@code accountId} may repeat; {@code from} inclusive and {@code to} exclusive, ISO-8601 instants on the entry time).
 * {@code JOURNAL_USE} and the owner are on the application methods; every answer is {@code private, no-store}.
 */
@RestController
@RequestMapping("/api/v1/journal/rule-alerts")
class RuleAlertController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final MyRuleAlerts alerts;

    RuleAlertController(MyRuleAlerts alerts) {
        this.alerts = alerts;
    }

    @GetMapping
    RuleAlertPage listMyRuleAlerts(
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
            @Parameter(schema = @Schema(allowableValues = {"AFTER_LOSS", "MAX_PER_DAY"}))
                    @RequestParam(required = false)
                    @Nullable
                    String rule,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        var filter = TradeFilter.of(accountId, instrumentId, setupId, status, tag, from, to);
        return alerts.listMyRuleAlerts(member(authentication), filter, rule, page, size);
    }

    @GetMapping("/summary")
    List<RuleAlertSummary> summariseMyRuleAlerts(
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
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        var filter = TradeFilter.of(accountId, instrumentId, setupId, status, tag, from, to);
        return alerts.summariseMyRuleAlerts(member(authentication), filter);
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
