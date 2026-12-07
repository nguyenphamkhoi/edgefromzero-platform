package com.edgefromzero.identity.passwordreset.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/auth/password/forgot}. The address shape is checked by the domain. */
public record ForgotPasswordRequest(
        @NotBlank @Size(max = 512) String email) {

    @Override
    public String toString() {
        return "ForgotPasswordRequest[***]";
    }
}
