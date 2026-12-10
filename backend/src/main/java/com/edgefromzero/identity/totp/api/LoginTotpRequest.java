package com.edgefromzero.identity.totp.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/auth/login/totp}: the ticket of the login step and a code or a recovery code. */
public record LoginTotpRequest(
        @NotBlank @Size(max = 256) String mfaTicket,
        @NotBlank @Size(max = 32) String code) {

    @Override
    public String toString() {
        return "LoginTotpRequest[***]";
    }
}
