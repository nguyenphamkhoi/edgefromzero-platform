package com.edgefromzero.notification.newsletter.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/public/newsletter/confirmation}: the token from the link's fragment. */
public record ConfirmationRequest(@NotBlank @Size(max = 512) String token) {

    /** The token is a secret: never in a log. */
    @Override
    public String toString() {
        return "ConfirmationRequest[***]";
    }
}
