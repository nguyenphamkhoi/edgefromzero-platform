package com.edgefromzero.journal.review.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.review.api.TradeReviewRequests.SaveTradeReviewRequest;
import com.edgefromzero.journal.review.application.TradeReviewView;
import com.edgefromzero.journal.review.application.TradeReviews;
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
 * JRN-08: the Review of the signed-in Member's Trade. {@code JOURNAL_USE} and the owner check are on the application
 * methods; the account is read from {@code Authentication}. Every answer is {@code private, no-store} (journal content).
 */
@RestController
@RequestMapping("/api/v1/journal/trades/{id}/review")
class TradeReviewController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final TradeReviews reviews;

    TradeReviewController(TradeReviews reviews) {
        this.reviews = reviews;
    }

    @GetMapping
    TradeReviewView getTradeReview(Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return reviews.getTradeReview(member(authentication), id);
    }

    @PutMapping
    TradeReviewView saveTradeReview(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody SaveTradeReviewRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return reviews.saveTradeReview(member(authentication), id, request.toCommand());
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
