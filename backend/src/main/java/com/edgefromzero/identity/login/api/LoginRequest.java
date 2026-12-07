package com.edgefromzero.identity.login.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/auth/login}. The address shape is checked by the domain; the password is never trimmed. */
public record LoginRequest(
        @NotBlank @Size(max = 512) String email,
        @NotBlank @Size(max = 128) String password) {

    @Override
    public String toString() {
        return "LoginRequest[***]";
    }
}
