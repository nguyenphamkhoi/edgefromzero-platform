package com.edgefromzero.identity.accountchange.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/auth/email-change/confirm}. The token is a secret: it never reaches a log. */
public record ConfirmEmailChangeRequest(
        @NotBlank @Size(max = 256) String token) {

    @Override
    public String toString() {
        return "ConfirmEmailChangeRequest[***]";
    }
}
