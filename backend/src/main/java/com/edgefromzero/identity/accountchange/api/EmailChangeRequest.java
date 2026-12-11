package com.edgefromzero.identity.accountchange.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/me/email-change}. The address and the password never reach a log. */
public record EmailChangeRequest(
        @NotBlank @Size(max = 254) String newEmail,
        @NotBlank @Size(max = 1024) String currentPassword) {

    @Override
    public String toString() {
        return "EmailChangeRequest[***]";
    }
}
