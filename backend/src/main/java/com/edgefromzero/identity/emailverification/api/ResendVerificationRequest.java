package com.edgefromzero.identity.emailverification.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/auth/verify-email/resend}. The address shape is checked by the domain. */
public record ResendVerificationRequest(
        @NotBlank @Size(max = 512) String email) {

    @Override
    public String toString() {
        return "ResendVerificationRequest[***]";
    }
}
