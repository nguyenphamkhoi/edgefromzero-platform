package com.edgefromzero.notification.newsletter.api;

import com.edgefromzero.notification.newsletter.application.RequestSubscription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/**
 * Body of {@code POST /api/v1/public/newsletter/subscriptions}. The address shape and its 254 characters are checked by
 * the domain after trimming; {@code website} is the honeypot.
 */
public record SubscriptionRequest(
        @NotBlank @Size(max = 512) String email,
        @Size(max = 2048) @Nullable String website,
        @Size(max = 4096) @Nullable String captchaToken) {

    RequestSubscription.Command toCommand() {
        return new RequestSubscription.Command(email, website, captchaToken);
    }

    /** The address never reaches a log through {@code toString()}. */
    @Override
    public String toString() {
        return "SubscriptionRequest[***]";
    }
}
