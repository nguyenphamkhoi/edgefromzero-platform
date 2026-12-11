package com.edgefromzero.content.preview.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The fragment value of a Preview link (43 characters of base64url). The length is checked by the application method, so
 * the answer's headers are set on a refusal too. The token is a secret: {@code toString} hides it.
 */
public record ReadPostPreviewRequest(
        @NotNull @Size(min = 43, max = 43) String token) {

    @Override
    public String toString() {
        return "ReadPostPreviewRequest[token=***]";
    }
}
