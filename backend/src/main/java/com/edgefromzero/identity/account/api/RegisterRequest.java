package com.edgefromzero.identity.account.api;

import com.edgefromzero.identity.account.application.RegisterCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/**
 * Body of {@code POST /api/v1/auth/register}. The limits that carry meaning (address shape, handle rules, password
 * policy) are checked by the domain, which answers with the precise error code. {@code website} is the honeypot.
 */
public record RegisterRequest(
        @NotBlank @Size(max = 512) String email,
        @NotBlank @Size(max = 1024) String password,
        @NotBlank @Size(max = 512) String displayName,
        @NotBlank @Size(max = 512) String handle,
        @Size(max = 2048) @Nullable String website,
        @Size(max = 4096) @Nullable String captchaToken) {

    RegisterCommand toCommand() {
        return new RegisterCommand(email, password, displayName, handle, website, captchaToken);
    }

    /** The password and the address never reach a log through {@code toString()}. */
    @Override
    public String toString() {
        return "RegisterRequest[***]";
    }
}
