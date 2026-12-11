package com.edgefromzero.notification.newsletter.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.notification.newsletter.application.MyNewsletter;
import com.edgefromzero.notification.newsletter.application.MyNewsletter.NewsletterSetting;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-06: the signed-in Member's newsletter setting (one checkbox on {@code /account/preferences}). Any signed-in
 * account ({@code /api/v1/me/**}), the token's {@code sub} only; every answer is {@code private, no-store}.
 */
@RestController
@RequestMapping("/api/v1/me/newsletter")
class MyNewsletterController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final MyNewsletter newsletter;

    MyNewsletterController(MyNewsletter newsletter) {
        this.newsletter = newsletter;
    }

    @GetMapping
    NewsletterSetting getMyNewsletterSubscription(@AuthenticationPrincipal Jwt jwt, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return newsletter.getMyNewsletterSubscription(subject(jwt));
    }

    @PutMapping
    NewsletterSetting setMyNewsletterSubscription(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SetNewsletterRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return newsletter.setMyNewsletterSubscription(subject(jwt), request.subscribed());
    }

    private static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
