package com.edgefromzero.forum.subscription.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.subscription.application.ForumSettings;
import com.edgefromzero.forum.subscription.application.MySubscriptions;
import com.edgefromzero.forum.subscription.application.SubscriptionView;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-10: the signed-in Member's Watch level of a Thread ({@code /api/v1/forum/threads/{number}/subscription}) or a
 * Category ({@code /api/v1/forum/categories/{slug}/subscription}), and their forum settings
 * ({@code /api/v1/me/forum-settings}). Permissions are on the application methods; every answer is
 * {@code private, no-store}.
 */
@RestController
class SubscriptionController {

    private static final String THREAD = "/api/v1/forum/threads/{number}/subscription";
    private static final String CATEGORY = "/api/v1/forum/categories/{slug}/subscription";
    private static final String SETTINGS = "/api/v1/me/forum-settings";
    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final MySubscriptions subscriptions;
    private final ForumSettings settings;

    SubscriptionController(MySubscriptions subscriptions, ForumSettings settings) {
        this.subscriptions = subscriptions;
        this.settings = settings;
    }

    @GetMapping(THREAD)
    SubscriptionView getMyThreadSubscription(
            Authentication authentication, @PathVariable long number, HttpServletResponse response) {
        noStore(response);
        return subscriptions.getMyThreadSubscription(member(authentication), number);
    }

    @PutMapping(THREAD)
    SubscriptionView setMyThreadSubscription(
            Authentication authentication,
            @PathVariable long number,
            @Valid @RequestBody SetSubscriptionRequest request,
            HttpServletResponse response) {
        noStore(response);
        return subscriptions.setMyThreadSubscription(member(authentication), number, request.level());
    }

    @DeleteMapping(THREAD)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearMyThreadSubscription(Authentication authentication, @PathVariable long number) {
        subscriptions.clearMyThreadSubscription(member(authentication), number);
    }

    @GetMapping(CATEGORY)
    SubscriptionView getMyCategorySubscription(
            Authentication authentication, @PathVariable String slug, HttpServletResponse response) {
        noStore(response);
        return subscriptions.getMyCategorySubscription(member(authentication), slug);
    }

    @PutMapping(CATEGORY)
    SubscriptionView setMyCategorySubscription(
            Authentication authentication,
            @PathVariable String slug,
            @Valid @RequestBody SetSubscriptionRequest request,
            HttpServletResponse response) {
        noStore(response);
        return subscriptions.setMyCategorySubscription(member(authentication), slug, request.level());
    }

    @DeleteMapping(CATEGORY)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearMyCategorySubscription(Authentication authentication, @PathVariable String slug) {
        subscriptions.clearMyCategorySubscription(member(authentication), slug);
    }

    @GetMapping(SETTINGS)
    ForumSettings.ForumSettingsView getMyForumSettings(Authentication authentication, HttpServletResponse response) {
        noStore(response);
        return settings.getMyForumSettings(member(authentication));
    }

    @PutMapping(SETTINGS)
    ForumSettings.ForumSettingsView setMyForumSettings(
            Authentication authentication,
            @Valid @RequestBody SetForumSettingsRequest request,
            HttpServletResponse response) {
        noStore(response);
        return settings.setMyForumSettings(member(authentication), request.autoWatch());
    }

    private static void noStore(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
