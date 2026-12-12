package com.edgefromzero.journal.weeklyreview.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.weeklyreview.api.WeeklyReviewRequests.CreateWeeklyReviewRequest;
import com.edgefromzero.journal.weeklyreview.api.WeeklyReviewRequests.RecomputeWeeklyReviewRequest;
import com.edgefromzero.journal.weeklyreview.api.WeeklyReviewRequests.UpdateWeeklyReviewRequest;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviewPage;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviews;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-11: the signed-in Member's Weekly reviews, addressed by ISO week ({@code 2026-W50}). {@code JOURNAL_USE} and the
 * owner check are on the application methods; every answer is {@code private, no-store} (journal content).
 */
@RestController
@RequestMapping("/api/v1/journal/weekly-reviews")
class WeeklyReviewController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final WeeklyReviews reviews;

    WeeklyReviewController(WeeklyReviews reviews) {
        this.reviews = reviews;
    }

    @GetMapping
    WeeklyReviewPage listMyWeeklyReviews(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return reviews.listMyWeeklyReviews(member(authentication), page, size);
    }

    @GetMapping("/{isoWeek}")
    WeeklyReviewResponse getMyWeeklyReview(
            Authentication authentication,
            @Parameter(schema = @Schema(example = "2026-W50")) @PathVariable String isoWeek,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return WeeklyReviewResponse.of(reviews.getMyWeeklyReview(member(authentication), isoWeek));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    WeeklyReviewResponse createWeeklyReview(
            Authentication authentication,
            @Valid @RequestBody CreateWeeklyReviewRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return WeeklyReviewResponse.of(reviews.createWeeklyReview(member(authentication), request.isoWeek()));
    }

    @PutMapping("/{isoWeek}")
    WeeklyReviewResponse updateWeeklyReview(
            Authentication authentication,
            @Parameter(schema = @Schema(example = "2026-W50")) @PathVariable String isoWeek,
            @Valid @RequestBody UpdateWeeklyReviewRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return WeeklyReviewResponse.of(reviews.updateWeeklyReview(
                member(authentication),
                isoWeek,
                request.notes(),
                request.focusNextWeek(),
                request.completed(),
                request.version()));
    }

    @PostMapping("/{isoWeek}/recompute")
    WeeklyReviewResponse recomputeWeeklyReview(
            Authentication authentication,
            @Parameter(schema = @Schema(example = "2026-W50")) @PathVariable String isoWeek,
            @Valid @RequestBody RecomputeWeeklyReviewRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return WeeklyReviewResponse.of(
                reviews.recomputeWeeklyReview(member(authentication), isoWeek, request.version()));
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
