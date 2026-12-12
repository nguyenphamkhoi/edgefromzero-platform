package com.edgefromzero.journal.plan.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.plan.api.TradePlanRequests.SaveTradePlanRequest;
import com.edgefromzero.journal.plan.application.TradePlanView;
import com.edgefromzero.journal.plan.application.TradePlans;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-05: the Plan of the signed-in Member's Trade. {@code JOURNAL_USE} and the owner check are on the application
 * methods; the account is read from {@code Authentication}. Every answer is {@code private, no-store} (journal content).
 */
@RestController
@RequestMapping("/api/v1/journal/trades/{id}/plan")
class TradePlanController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final TradePlans plans;

    TradePlanController(TradePlans plans) {
        this.plans = plans;
    }

    @GetMapping
    TradePlanView getTradePlan(Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return plans.getTradePlan(member(authentication), id);
    }

    @PutMapping
    TradePlanView saveTradePlan(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody SaveTradePlanRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return plans.saveTradePlan(member(authentication), id, request.setupId(), request.toCommand());
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
