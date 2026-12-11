package com.edgefromzero.notification.newsletter.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.notification.newsletter.application.ConfirmSubscription;
import com.edgefromzero.notification.newsletter.application.RequestSubscription;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-06: the Newsletter form and its Double opt-in, without a login. The request answers {@code 202 {}} for every
 * address, known or not; the confirmation takes the token the SPA read from the link's fragment (ADR 0026).
 */
@RestController
@RequestMapping("/api/v1/public/newsletter")
class PublicNewsletterController {

    private final RequestSubscription requestSubscription;
    private final ConfirmSubscription confirmSubscription;
    private final ClientIpResolver clientIps;

    PublicNewsletterController(
            RequestSubscription requestSubscription,
            ConfirmSubscription confirmSubscription,
            ClientIpResolver clientIps) {
        this.requestSubscription = requestSubscription;
        this.confirmSubscription = confirmSubscription;
        this.clientIps = clientIps;
    }

    @PostMapping("/subscriptions")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String, Object> requestNewsletterSubscription(
            @Valid @RequestBody SubscriptionRequest request, HttpServletRequest http, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        requestSubscription.requestNewsletterSubscription(request.toCommand(), clientIps.resolve(http));
        return Map.of();
    }

    @PostMapping("/confirmation")
    NewsletterConfirmation confirmNewsletterSubscription(
            @Valid @RequestBody ConfirmationRequest request, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return new NewsletterConfirmation(confirmSubscription.confirmNewsletterSubscription(request.token()));
    }
}
