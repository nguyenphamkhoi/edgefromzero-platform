package com.edgefromzero.identity.deletion.api;

import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/** Body of {@code POST /api/v1/me/deletion}: the current password, left out by an account that has none. */
public record DeletionRequest(@Size(max = 1024) @Nullable String password) {

    @Override
    public String toString() {
        return "DeletionRequest[***]";
    }
}
