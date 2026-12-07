package com.edgefromzero.identity.totp.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of confirm and disable: a 6-digit code (or, to disable, a recovery code). */
public record CodeRequest(@NotBlank @Size(max = 32) String code) {

    @Override
    public String toString() {
        return "CodeRequest[***]";
    }
}
