package com.edgefromzero.content.progress.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.progress.application.MyReadingProgress;
import com.edgefromzero.content.progress.application.ReadingProgressPage;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * CMS-14: the signed-in Member's Reading progress. Any signed-in account ({@code /api/v1/me/**}); the Member is the
 * token's subject, never a path or query value. Every answer is {@code private, no-store}.
 */
@RestController
@RequestMapping("/api/v1/me/reading-progress")
class MyReadingProgressController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final MyReadingProgress progress;

    MyReadingProgressController(MyReadingProgress progress) {
        this.progress = progress;
    }

    @GetMapping
    ReadingProgressPage listMyReadingProgress(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @Nullable String seriesSlug,
            @RequestParam(required = false) @Nullable UUID postId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return progress.listMyReadingProgress(subject(jwt), seriesSlug, postId, page, size);
    }

    @PutMapping("/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markPostRead(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID postId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        progress.markPostRead(subject(jwt), postId);
    }

    @DeleteMapping("/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markPostUnread(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID postId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        progress.markPostUnread(subject(jwt), postId);
    }

    private static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
