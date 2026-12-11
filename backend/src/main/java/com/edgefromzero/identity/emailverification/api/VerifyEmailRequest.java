package com.edgefromzero.identity.emailverification.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/auth/verify-email}. The token is a secret: it never reaches a log. */
public record VerifyEmailRequest(@NotBlank @Size(max = 256) String token) {

    @Override
    public String toString() {
        return "VerifyEmailRequest[***]";
    }
}
