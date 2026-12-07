package com.edgefromzero.identity.passwordreset.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/auth/invitation/accept}. The token and the password never reach a log. */
public record AcceptInvitationRequest(
        @NotBlank @Size(max = 256) String token,
        @NotBlank @Size(max = 1024) String password) {

    @Override
    public String toString() {
        return "AcceptInvitationRequest[***]";
    }
}
