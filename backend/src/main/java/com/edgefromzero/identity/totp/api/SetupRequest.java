package com.edgefromzero.identity.totp.api;

import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/** Body of setup: the current password; absent for an account without one (OAuth only), which needs a recent login. */
public record SetupRequest(@Size(max = 1024) @Nullable String password) {

    @Override
    public String toString() {
        return "SetupRequest[***]";
    }
}
